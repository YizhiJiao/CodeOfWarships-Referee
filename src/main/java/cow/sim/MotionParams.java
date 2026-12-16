package cow.sim;

/**
 * Motion constants for one ship type. The values live in the generated {@link ShipData}.
 * Display metres: m/s, m/s^2 per unit mass, 1/m, 1/s.
 */
public final class MotionParams {
    /** Gear speeds in m/s for gears -1 (astern), 0 (stop), 1..4 (1/4 .. full); index gear + 1. */
    public final double[] gearSpeed;
    /** Drag coefficients, ahead (u >= 0) and astern, 1/m. */
    public final double dragFwd, dragBack;
    /** Full engine thrust ahead and astern, m/s^2. */
    public final double thrustFwd, thrustBack;
    /** Engine thrust change per sub-step, ahead and astern, m/s^2. */
    public final double powerStepFwd, powerStepBack;
    /** Low-speed boost: below these speeds (m/s) the thrust is boostThrust instead of the engine power. */
    public final double boostSpeedFwd, boostSpeedBack, boostThrustFwd, boostThrustBack;
    /** Sway damping: (swayDampSpeed |u| + swayDampConst) v. */
    public final double swayDampSpeed, swayDampConst;
    /** Rudder yaw moment: rudderMoment rudder u |u|. */
    public final double rudderMoment;
    /** Yaw damping: (yawDampSpeed |u| + yawDampConst) r. */
    public final double yawDampSpeed, yawDampConst;
    /** Rudder movement per sub-step, as a fraction of full rudder. */
    public final double rudderStep;
    /** Rest friction: v and r move this much towards 0 every sub-step, stopping at 0. */
    public final double swayStopStep, yawStopStep;

    public MotionParams(double[] gearSpeed, double dragFwd, double dragBack, double thrustFwd, double thrustBack,
                        double powerStepFwd, double powerStepBack, double boostSpeedFwd, double boostSpeedBack,
                        double boostThrustFwd, double boostThrustBack, double swayDampSpeed, double swayDampConst,
                        double rudderMoment, double yawDampSpeed, double yawDampConst, double rudderStep,
                        double swayStopStep, double yawStopStep) {
        if (gearSpeed.length != Ship.MAX_GEAR - Ship.MIN_GEAR + 1)
            throw new IllegalArgumentException("gearSpeed needs one entry per gear");
        this.gearSpeed = gearSpeed.clone();
        this.dragFwd = dragFwd;
        this.dragBack = dragBack;
        this.thrustFwd = thrustFwd;
        this.thrustBack = thrustBack;
        this.powerStepFwd = powerStepFwd;
        this.powerStepBack = powerStepBack;
        this.boostSpeedFwd = boostSpeedFwd;
        this.boostSpeedBack = boostSpeedBack;
        this.boostThrustFwd = boostThrustFwd;
        this.boostThrustBack = boostThrustBack;
        this.swayDampSpeed = swayDampSpeed;
        this.swayDampConst = swayDampConst;
        this.rudderMoment = rudderMoment;
        this.yawDampSpeed = yawDampSpeed;
        this.yawDampConst = yawDampConst;
        this.rudderStep = rudderStep;
        this.swayStopStep = swayStopStep;
        this.yawStopStep = yawStopStep;
    }

    /** Speed of a gear, m/s. */
    public double gearSpeed(int gear) {
        return gearSpeed[gear + 1];
    }
}
