package com.pride.gizmos;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.MathHelper;
import nl.melonstudios.create.aeronautics.AeroForces;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;
import valkyrienwarfare.api.TransformType;

import javax.annotation.Nullable;
import net.minecraft.util.math.BlockPos;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The flight computer of one ship (in the spirit of Flight Control / G&G's Ship Control Module, written from scratch):
 * reads the pilot's keys or an autopilot command, and turns them into
 * - per-direction thrust levels for every AUTO thruster, from where each one points (6 ship-space bins; a bin's level
 *   is the force the ship needs that way / what all thrusters pushing that way can give), with gravity compensation
 *   through an integrator (so balloons / burners carrying part of the weight just lower it);
 * - attitude: auto-level (or held pitch / roll targets), heading hold, yaw rate from A/D, RCS yaw demand;
 * - altitude hold, hover (brake to a stop when no key is held), max speed, climb rate.
 * Runs on the VS physics thread as an extra force source of the ship's Physics Assembler (AeroForces.EXTRA).
 */
public final class Flight implements AeroForces.Source {
    static final Map<UUID, Flight> SHIPS = new ConcurrentHashMap<>();

    final UUID id;
    /** last server tick something (thruster, controller, ACC) touched this computer */
    volatile long seen;

    // ------------------------------------------------ commands (server -> physics)
    /** pilot keys (GizmoBridge bits), -1 = no pilot */
    volatile int keys = -1;
    /** a controller / ACC on board wants the computer on (hover when idle) */
    volatile long controllerTick = -100;
    volatile boolean levelOn = true, holdAlt, holdHeading = true, hover = true;
    volatile double altTarget = Double.NaN, headingTarget = Double.NaN, pitchTarget, rollTarget;
    volatile double maxSpeed = 14, climbRate = 6, boost = 1.6;
    /** autopilot: wanted world velocity (x, y, z) or null; and a yaw target in degrees (NaN = keep) */
    @Nullable
    volatile double[] autoVel;
    volatile double autoHeading = Double.NaN;
    /** node graph overrides: thruster group name -> 0..1 */
    final Map<String, Double> groups = new ConcurrentHashMap<>();
    volatile long groupsTick = -100;
    // ------------------------------------------------ Flight Control blocks (FlightControl.java); each "tick" = last server tick it spoke
    /** Attitude Stabilizer: mode 1 level, 2 level + heading, 3 hold attitude; P / D */
    volatile long attTick = -100; volatile int attMode; volatile double attP = 5, attD = 1, holdPitch, holdRoll;
    /** Altitude Stabilizer: mode 0 hold current, 1 hold set, 2 minimum; set altitude (NaN = capture) */
    volatile long altTick = -100; volatile int altMode; volatile double altP = 10, altD = 5, altSet = Double.NaN;
    /** Velocity Coupler: wanted body-frame velocity (x right, y up, z forward; NaN = axis not coupled), P */
    volatile long velTick = -100; volatile double[] velBody = {0, 0, 0}; volatile double velP = 1.6;
    /** Angular Velocity Coupler: wanted body rates rad/s (x pitch, y yaw, z roll; NaN = free), P */
    volatile long angTick = -100; volatile double[] angBody = {0, 0, 0}; volatile double angP = 1;
    /** Distance Coupler: extra world velocity toward its interval */
    volatile long distTick = -100; volatile double[] distVel = {0, 0, 0};
    /** Flight Control Terminal (mouse flight): pilot's look yaw / pitch, max bank */
    volatile long mouseTick = -100; volatile double mouseYaw, mousePitch, maxBank = 35;
    /** Forward Indicator / Nose Direction: ship-space forward */
    volatile long fwdTick = -100, fwdLock = -100; volatile double[] fwdShip = {0, 0, 1};
    /** Flight Control Computer: consider gravity, fit iterations; Creative FCC: push at the centre of mass (no engines) */
    volatile boolean gravity = true;
    volatile int iterations = 60;
    volatile long directTick = -100;
    /** FCC debug mode: a test wrench (ship space, fraction of what the engines can do) - applied only with Apply */
    volatile long debugTick = -100; volatile double[] debugWrench = new double[6]; volatile boolean debugApply;
    /** for the FCC screen: target / actual force + torque (ship space, N and N m), residual force the engines miss */
    volatile double[] target = new double[6], actual = new double[6], residual = new double[3];
    /** sonic boom: speed (m/s) above which the craft booms, -1 = off */
    volatile double boomSpeed = -1;
    volatile boolean boomed;

    static boolean recent(long then, long now) { return now - then < 6 && then <= now; }

    /** motion trails (wing tips) on/off - client effect setting copied from the controller */
    volatile boolean trails;

    // ------------------------------------------------ capacity (server, summed by thrusters each tick)
    private final double[] capAcc = new double[6];
    private long capTick = -1;
    volatile double[] cap = new double[6];

    // ------------------------------------------------ outputs (physics -> server / HUD)
    volatile double[] bins = new double[6];
    volatile double rcsYaw;
    volatile double mass, alt, speed, vs, heading, pitch, roll, yawRate, liftIntegral = Double.NaN;
    volatile double comX, comY, comZ;
    volatile boolean running;
    private int dbg;

    private Flight(UUID id) { this.id = id; }

    /** the computer of this ship (created + hooked into the ship's force hub on first use) */
    static Flight of(PhysicsObject ship, long tick) {
        Flight f = SHIPS.computeIfAbsent(ship.getUuid(), k -> {
            Flight n = new Flight(k);
            List<AeroForces.Source> l = AeroForces.EXTRA.computeIfAbsent(k, x -> new CopyOnWriteArrayList<>());
            l.add(n);
            return n;
        });
        f.seen = tick;
        return f;
    }

    @Nullable
    static Flight get(@Nullable PhysicsObject ship) { return ship == null ? null : SHIPS.get(ship.getUuid()); }

    /** server tick housekeeping: forget computers of ships nobody touched for 10 s */
    static void cleanup(long tick) {
        SHIPS.values().removeIf(f -> {
            if (tick - f.seen < 200 && f.seen <= tick) return false;
            List<AeroForces.Source> l = AeroForces.EXTRA.get(f.id);
            if (l != null) l.remove(f);
            return true;
        });
    }

    /** a thruster's share of the push in one ship-space direction (bin = EnumFacing index of the push) */
    void capacity(long tick, int bin, double newtons) {
        synchronized (this.capAcc) {
            if (tick != this.capTick) {
                this.cap = this.capAcc.clone();
                java.util.Arrays.fill(this.capAcc, 0);
                this.capTick = tick;
            }
            this.capAcc[bin] += newtons;
        }
    }

    /** last tick a controller on this ship had no power: the computer is down */
    volatile long noPowerTick = -100;

    boolean active(long tick) {
        return tick - this.noPowerTick >= 10 && (this.keys >= 0 || this.autoVel != null || tick - this.controllerTick < 10
                || recent(this.attTick, tick) || recent(this.altTick, tick) || recent(this.velTick, tick) || recent(this.angTick, tick) || recent(this.mouseTick, tick));
    }

    /** level 0..1 for an AUTO thruster pushing the ship toward `push` (ship space) */
    double binLevel(EnumFacing push) { return this.bins[push.getIndex()]; }

    // ------------------------------------------------ per-thruster trim (thrust shared out by position, like a flight controller)
    private final List<double[]> engAcc = new java.util.ArrayList<>();
    private long engTick = -1;
    volatile List<double[]> engines = new java.util.ArrayList<>();
    final Map<BlockPos, Double> trimmed = new ConcurrentHashMap<>();

    /** an AUTO engine at pos (ship space) pushing along `push` with `newtons` at full */
    void engine(long tick, BlockPos pos, EnumFacing push, double newtons) {
        synchronized (this.engAcc) {
            if (tick != this.engTick) {
                this.engines = new java.util.ArrayList<>(this.engAcc);
                this.engAcc.clear();
                this.engTick = tick;
            }
            this.engAcc.add(new double[]{pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, push.getIndex(), newtons});
        }
    }

    /** this engine's level: its direction's share, trimmed by where it sits so the thrust also holds the attitude */
    double level(BlockPos pos, EnumFacing push) {
        Double d = this.trimmed.get(pos);
        return d != null ? d : this.binLevel(push);
    }

    @Nullable
    Double group(String name, long tick) {
        if (name.isEmpty() || tick - this.groupsTick > 10) return null;
        return this.groups.get(name);
    }

    // ================================================================== physics thread
    @Override
    public void physics(AeroForces.Phys p) {
        PhysicsObject ship = p.ship;
        Vector3d vel = p.calc.getLinearVelocity();
        Vector3d w = p.calc.getAngularVelocity();
        Vector3dc comL = p.calc.getPhysCenterOfMass();
        if (vel == null || w == null || comL == null) return;
        double m = p.mass();
        Vector3d com = p.worldPos(comL);
        long tick = ship.getWorld().getTotalWorldTime();
        Vector3dc fl = p.forward();
        Vector3d fwdL = recent(this.fwdTick, tick) ? new Vector3d(this.fwdShip[0], this.fwdShip[1], this.fwdShip[2]) : fl == null ? new Vector3d(0, 0, 1) : new Vector3d(fl);
        Vector3d fwd = p.worldDir(fwdL), up = p.worldDir(new Vector3d(0, 1, 0));
        Vector3d right = new Vector3d(fwd).cross(up);
        double heading = Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        this.mass = m;
        this.comX = com.x; this.comY = com.y; this.comZ = com.z;
        this.alt = com.y;
        this.speed = vel.length();
        this.vs = vel.y;
        this.heading = heading;
        this.pitch = Math.toDegrees(Math.asin(MathHelper.clamp(fwd.y, -1, 1)));
        this.roll = Math.toDegrees(Math.asin(MathHelper.clamp(-right.y, -1, 1)));
        this.yawRate = w.dot(up);

        boolean on = this.active(tick);
        boolean direct = recent(this.directTick, tick), debug = recent(this.debugTick, tick);
        this.running = on;
        if (!on) { java.util.Arrays.fill(this.bins, 0); this.rcsYaw = 0; this.liftIntegral = Double.NaN; return; }
        int k = this.keys;
        boolean piloted = k >= 0;
        double dt = Math.max(1e-3, p.calc.getPhysicsTimeDeltaPerPhysTick());

        // ---------------- wanted velocity
        double[] auto = this.autoVel;
        Vector3d want = new Vector3d();
        double fwdKey = piloted ? ((k & GizmoBridge.FORWARD) != 0 ? 1 : 0) - ((k & GizmoBridge.BACK) != 0 ? 1 : 0) : 0;
        double upKey = piloted ? ((k & GizmoBridge.UP) != 0 ? 1 : 0) - ((k & GizmoBridge.DOWN) != 0 ? 1 : 0) : 0;
        double turnKey = piloted ? ((k & GizmoBridge.LEFT) != 0 ? 1 : 0) - ((k & GizmoBridge.RIGHT) != 0 ? 1 : 0) : 0;
        boolean att = recent(this.attTick, tick), altFc = recent(this.altTick, tick), velFc = recent(this.velTick, tick), angFc = recent(this.angTick, tick), mouse = recent(this.mouseTick, tick);
        if (altFc) {
            this.holdAlt = true;
            if (this.altMode > 0 && !Double.isNaN(this.altSet)) this.altTarget = this.altSet;
        }
        if (auto != null && fwdKey == 0 && upKey == 0) want.set(auto[0], auto[1], auto[2]);
        else {
            Vector3d flat = new Vector3d(fwd.x, 0, fwd.z);
            if (flat.lengthSquared() > 1e-6) flat.normalize();
            double sp = this.maxSpeed * (piloted && (k & GizmoBridge.SPRINT) != 0 ? this.boost : 1);
            want.set(flat.mul(fwdKey * sp));
            if (this.holdAlt && (Double.isNaN(this.altTarget) || upKey != 0)) this.altTarget = com.y;   // Space / X move the held altitude
            if (upKey != 0) want.y = upKey * this.climbRate;
            else if (this.holdAlt && !Double.isNaN(this.altTarget)) {
                double kp = altFc ? this.altP * 0.06 : 0.6;
                want.y = MathHelper.clamp((this.altTarget - com.y) * kp, -this.climbRate, this.climbRate);
                if (altFc && this.altMode == 2 && com.y >= this.altTarget) want.y = vel.y;          // Minimum: lifts only below the set altitude
            }
            if (!this.hover && fwdKey == 0) { want.x = vel.x; want.z = vel.z; }   // coast instead of braking
            if (velFc && fwdKey == 0 && upKey == 0) {                             // Velocity Coupler: body-frame target, no input = brake to zero
                double[] vb = this.velBody;
                Vector3d bodyV = new Vector3d(right).mul(Double.isNaN(vb[0]) ? 0 : vb[0]).add(new Vector3d(up).mul(Double.isNaN(vb[1]) ? 0 : vb[1]))
                        .add(new Vector3d(fwd).mul(Double.isNaN(vb[2]) ? 0 : vb[2]));
                if (!Double.isNaN(vb[0]) || !Double.isNaN(vb[2])) { want.x = bodyV.x; want.z = bodyV.z; }
                if (!Double.isNaN(vb[1]) && !(this.holdAlt && vb[1] == 0)) want.y = bodyV.y;
            }
        }
        if (recent(this.distTick, tick)) want.add(this.distVel[0], this.distVel[1], this.distVel[2]);

        // ---------------- acceleration: PI on vertical speed (integrator = weight the thrusters must carry), P sideways
        if (Double.isNaN(this.liftIntegral)) this.liftIntegral = this.gravity ? 9.81 : 0;
        double ey = want.y - vel.y;
        double li = this.gravity ? MathHelper.clamp(this.liftIntegral + ey * 1.2 * dt, 0, 20) : 0;   // Consider Gravity off: no weight carried
        this.liftIntegral = li;
        double kh = velFc ? this.velP : 1.6, kv = altFc ? 0.4 * this.altD : 2.0;
        Vector3d acc = new Vector3d((want.x - vel.x) * kh, ey * kv + li, (want.z - vel.z) * kh);
        double h = Math.sqrt(acc.x * acc.x + acc.z * acc.z);
        if (h > 8) { acc.x *= 8 / h; acc.z *= 8 / h; }
        Vector3d force = acc.mul(m);
        Vector3d local = new Vector3d(force);
        ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(local, TransformType.GLOBAL_TO_SUBSPACE);
        Vector3d preview = null;
        if (debug) {                                                               // FCC debug: a preset test wrench (on top of carrying the weight)
            double[] dw = this.debugWrench, c0 = this.cap;
            double capF = 0;
            for (double c : c0) capF = Math.max(capF, c);
            preview = new Vector3d(dw[0] * capF, dw[1] * capF, dw[2] * capF);
            if (this.debugApply) {
                Vector3d g = new Vector3d(0, this.gravity ? 9.81 * m : 0, 0);
                ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(g, TransformType.GLOBAL_TO_SUBSPACE);
                local.set(g).add(preview);
            }
        }
        double[] cap = this.cap, out = new double[6];
        for (EnumFacing f : EnumFacing.VALUES) {
            double need = local.x * f.getFrontOffsetX() + local.y * f.getFrontOffsetY() + local.z * f.getFrontOffsetZ();
            out[f.getIndex()] = need <= 0 || cap[f.getIndex()] <= 0 ? 0 : Math.min(1, need / cap[f.getIndex()]);
        }
        this.bins = out;
        if (direct) {                                                              // Creative FCC: the force straight at the centre of mass
            this.bins = new double[6];
            p.pushLocal(comL, new Vector3d(local));
            java.util.Arrays.fill(out, 0);
        }

        // what the thrusters cannot give sideways, a tilt of the whole ship gives (quadcopter style, max 25 deg)
        Vector3d got = new Vector3d();
        for (EnumFacing f : EnumFacing.VALUES) {
            double n = out[f.getIndex()] * cap[f.getIndex()];
            got.add(f.getFrontOffsetX() * n, f.getFrontOffsetY() * n, f.getFrontOffsetZ() * n);
        }
        Vector3d residual = new Vector3d(local).sub(got);
        this.residual = new double[]{residual.x, residual.y, residual.z};
        this.target = new double[]{local.x, local.y, local.z, 0, 0, 0};
        ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(residual, TransformType.SUBSPACE_TO_GLOBAL);
        Vector3d tilt = new Vector3d(residual.x / m, 0, residual.z / m);
        double tl = tilt.length(), maxTilt = 9.81 * Math.tan(Math.toRadians(25));
        if (tl > maxTilt) tilt.mul(maxTilt / tl);
        if (cap[EnumFacing.UP.getIndex()] <= 0) tilt.set(0, 0, 0);      // nothing lifts: tilting would not help
        if (Gizmos.Conf.debugFlight && ++this.dbg % 300 == 0)
            Gizmos.LOG.info("flight {} vel {} want {} localF {} cap {} bins {} tilt {} up {} keys {}", this.id, vel, want, local,
                    java.util.Arrays.toString(cap), java.util.Arrays.toString(out), tilt, up, k);

        // ---------------- attitude: level / held pitch+roll, heading hold, yaw rate
        double pitchT = this.pitchTarget, rollT = this.rollTarget;
        boolean level = this.levelOn, headingHold = this.holdHeading;
        if (att) {
            level = this.attMode >= 1;
            headingHold = this.attMode >= 2;
            if (this.attMode == 3) { pitchT = this.holdPitch; rollT = this.holdRoll; }
        }
        if (mouse) {                                                               // Flight Control Terminal: follow the pilot's view, bank into turns
            double err = MathHelper.wrapDegrees(this.mouseYaw - heading);
            pitchT = MathHelper.clamp(-this.mousePitch, -45, 45);
            rollT = MathHelper.clamp(err * 1.5, -this.maxBank, this.maxBank);
            this.headingTarget = this.mouseYaw;
            level = true;
            headingHold = true;
        }
        if (angFc) {                                                               // Angular Velocity Coupler: pitch / roll rates move the held attitude
            double[] ab = this.angBody;
            if (!Double.isNaN(ab[0]) && ab[0] != 0) { this.holdPitch = MathHelper.clamp(this.pitch + Math.toDegrees(ab[0]) * 0.25, -60, 60); pitchT = this.holdPitch; level = true; }
            if (!Double.isNaN(ab[2]) && ab[2] != 0) { this.holdRoll = MathHelper.clamp(this.roll + Math.toDegrees(ab[2]) * 0.25, -60, 60); rollT = this.holdRoll; level = true; }
        }
        Vector3d attTorque = level ? this.attitude(p, up, fwd, w, pitchT, rollT, tilt, att ? this.attP : 5, att ? 1.5 + 2 * this.attD : 3.5) : new Vector3d();
        Vector3d dbgTorque = null;
        if (debug) {
            double[] dw = this.debugWrench;
            Matrix3d in0 = p.calc.getPhysMOITensor();
            dbgTorque = in0 == null ? new Vector3d() : in0.transform(p.worldDir(new Vector3d(dw[3], dw[4], dw[5])).mul(2.0), new Vector3d());
            if (this.debugApply) attTorque = dbgTorque;
        }
        double yawWant;
        if (angFc && !Double.isNaN(this.angBody[1]) && turnKey == 0) { yawWant = MathHelper.clamp(this.angBody[1], -1.5, 1.5); this.headingTarget = Double.NaN; }
        else if (turnKey != 0) { yawWant = turnKey * 0.6; this.headingTarget = Double.NaN; }
        else {
            double target = !Double.isNaN(this.autoHeading) ? this.autoHeading : this.headingTarget;
            if (Double.isNaN(target) && headingHold) { this.headingTarget = heading; target = heading; }
            yawWant = Double.isNaN(target) ? 0 : MathHelper.clamp(-MathHelper.wrapDegrees(target - heading) * 0.04, -0.6, 0.6);   // MC yaw grows turning right; + yaw rate = left
        }
        double yawErr = yawWant - this.yawRate;
        this.rcsYaw = MathHelper.clamp(yawErr * 2, -1, 1);
        Matrix3d inertia = p.calc.getPhysMOITensor();
        if (inertia != null && !(piloted && turnKey != 0) && !(debug && this.debugApply)) {         // a seated pilot's A/D is turned by the helm itself
            Vector3d yawAlpha = new Vector3d(up).mul((yawWant - this.yawRate) * 3.0 * (angFc ? this.angP : 1));
            attTorque.add(inertia.transform(yawAlpha, new Vector3d()));
        }
        Vector3d tq = new Vector3d(attTorque);
        ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(tq, TransformType.GLOBAL_TO_SUBSPACE);
        this.target = new double[]{local.x, local.y, local.z, tq.x, tq.y, tq.z};
        this.actual = new double[]{got.x, got.y, got.z, 0, 0, 0};
        if (direct) { p.calc.addTorque(attTorque); this.actual = this.target.clone(); return; }
        if (preview != null && !this.debugApply) {                                   // Preview: what the engines would make of the test wrench - shown, not flown
            Vector3d pt = new Vector3d(dbgTorque);
            ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(pt, TransformType.GLOBAL_TO_SUBSPACE);
            Vector3d pa = new Vector3d();
            for (EnumFacing f : EnumFacing.VALUES) {
                double need = preview.x * f.getFrontOffsetX() + preview.y * f.getFrontOffsetY() + preview.z * f.getFrontOffsetZ();
                double n = need <= 0 ? 0 : Math.min(need, cap[f.getIndex()]);
                pa.add(f.getFrontOffsetX() * n, f.getFrontOffsetY() * n, f.getFrontOffsetZ() * n);
            }
            this.share(p, comL, out, attTorque);
            this.target = new double[]{preview.x, preview.y, preview.z, pt.x, pt.y, pt.z};
            this.actual = new double[]{pa.x, pa.y, pa.z, this.actual[3], this.actual[4], this.actual[5]};
            return;
        }
        this.share(p, comL, out, attTorque);
    }

    /**
     * Thrust sharing by position: each AUTO engine's level is its direction's level plus a trim, chosen (least squares)
     * so all engines together also make the attitude torque and cancel the twist an off-centre centre of mass gives
     * equal thrust. What the engines cannot make is added as a gyro torque.
     */
    private void share(AeroForces.Phys p, Vector3dc comL, double[] base, Vector3d torqueWorld) {
        List<double[]> eng = this.engines;
        Vector3d need = new Vector3d(torqueWorld);
        p.ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(need, TransformType.GLOBAL_TO_SUBSPACE);
        Vector3d wanted = new Vector3d(need);
        Matrix3d a = new Matrix3d().zero();
        Vector3d[] lever = new Vector3d[eng.size()];
        for (int i = 0; i < eng.size(); i++) {
            double[] e = eng.get(i);
            EnumFacing f = EnumFacing.getFront((int) e[3]);
            Vector3d r = new Vector3d(e[0], e[1], e[2]).sub(comL);
            Vector3d l = r.cross(f.getFrontOffsetX(), f.getFrontOffsetY(), f.getFrontOffsetZ(), new Vector3d());
            lever[i] = l;
            double b = base[(int) e[3]];
            need.sub(new Vector3d(l).mul(b * e[4]));                      // the twist equal levels already make
            double c2 = e[4] * e[4];
            a.m00 += c2 * l.x * l.x; a.m01 += c2 * l.x * l.y; a.m02 += c2 * l.x * l.z;
            a.m10 += c2 * l.y * l.x; a.m11 += c2 * l.y * l.y; a.m12 += c2 * l.y * l.z;
            a.m20 += c2 * l.z * l.x; a.m21 += c2 * l.z * l.y; a.m22 += c2 * l.z * l.z;
        }
        double tr = a.m00 + a.m11 + a.m22;
        if (eng.isEmpty() || tr < 1e-3) {
            this.trimmed.clear();
            p.calc.addTorque(torqueWorld);
            return;
        }
        double eps = tr * 1e-3 * 60.0 / Math.max(15, this.iterations);           // more fit iterations = a tighter (less damped) fit
        a.m00 += eps; a.m11 += eps; a.m22 += eps;
        Vector3d lambda = a.invert().transform(new Vector3d(need));
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        Vector3d made = new Vector3d();
        for (int i = 0; i < eng.size(); i++) {
            double[] e = eng.get(i);
            double lv = MathHelper.clamp(base[(int) e[3]] + e[4] * lever[i].dot(lambda), 0, 1);
            made.add(new Vector3d(lever[i]).mul(lv * e[4]));
            BlockPos bp = new BlockPos(e[0], e[1], e[2]);
            this.trimmed.put(bp, lv);
            seen.add(bp);
        }
        this.trimmed.keySet().retainAll(seen);
        // what the engines cannot make (no lever that way, or saturated) comes from the computer's gyro
        this.actual = new double[]{this.actual[0], this.actual[1], this.actual[2], made.x, made.y, made.z};
        Vector3d rest = wanted.sub(made);
        p.ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(rest, TransformType.SUBSPACE_TO_GLOBAL);
        p.calc.addTorque(rest);
    }

    /** torque that turns the deck toward the wanted up vector (level, or tilted by pitch / roll degrees) */
    private Vector3d attitude(AeroForces.Phys p, Vector3d up, Vector3d fwd, Vector3d w, double pitchDeg, double rollDeg, Vector3d tilt, double kp, double kd) {
        Matrix3d inertia = p.calc.getPhysMOITensor();
        if (inertia == null) return new Vector3d();
        Vector3d flat = new Vector3d(fwd.x, 0, fwd.z);
        if (flat.lengthSquared() < 1e-6) flat.set(0, 0, 1);
        flat.normalize();
        Vector3d side = new Vector3d(flat).cross(0, 1, 0, new Vector3d());
        Vector3d wantUp = new Vector3d(0, 1, 0)
                .rotateAxis(Math.toRadians(pitchDeg), side.x, side.y, side.z)
                .rotateAxis(Math.toRadians(rollDeg), flat.x, flat.y, flat.z);
        wantUp.add(tilt.x / 9.81, 0, tilt.z / 9.81).normalize();
        double wUp = w.dot(up);
        Vector3d err = new Vector3d(up).cross(wantUp);
        Vector3d wTilt = new Vector3d(w).sub(new Vector3d(up).mul(wUp));
        Vector3d alpha = err.mul(kp).sub(wTilt.mul(kd));
        return inertia.transform(alpha, new Vector3d());
    }
}
