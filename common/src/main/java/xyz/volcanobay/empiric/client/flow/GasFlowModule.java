package xyz.volcanobay.empiric.client.flow;

import foundry.veil.api.quasar.emitters.module.UpdateParticleModule;
import foundry.veil.api.quasar.particle.QuasarParticle;

final class GasFlowModule implements UpdateParticleModule {

    private final FlowTracer tracer = new FlowTracer();
    private final FlowTracer.Settings settings;
    private final boolean trail;
    private final boolean speedColor;
    private FlowTrail recorded;

    GasFlowModule(FlowTracer.Settings settings, boolean trail, boolean speedColor) {
        this.settings = settings;
        this.trail = trail;
        this.speedColor = speedColor;
    }

    @Override
    public void update(QuasarParticle particle) {
        if (!tracer.step(FlowTracers.FIELD, particle.getPosition(), particle.getVelocity(), particle.getRandomSource(), settings)) {
            particle.remove();
            return;
        }
        if (!trail) {
            return;
        }
        if (recorded == null) {
            recorded = new FlowTrail(particle, speedColor);
            FlowTracers.addTrail(recorded);
        }
        recorded.push(particle.getPosition(), particle.getVelocity().length() * 20);
    }
}
