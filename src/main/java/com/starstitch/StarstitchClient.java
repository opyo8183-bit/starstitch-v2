package com.starstitch;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/** All visuals: a few hundred flat glowing quads, so weak GPUs cope. */
public class StarstitchClient implements ClientModInitializer {
    private static final int PULL = 30, DARK = 48, BLAST = 56, END = 96;
    private static final int CYAN = 0x40D8FF, GOLD = 0xFFC233, VIOLET = 0x9050FF, WHITE = 0xFFFFFF;

    private static final class Strike {
        final StrikePayload data;
        int age;
        Strike(StrikePayload data) { this.data = data; }
    }

    private static final List<Strike> STRIKES = new ArrayList<>();

    private VertexConsumer out;
    private Matrix4f pose;
    private Vec3 cam;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(StrikePayload.TYPE,
                (payload, context) -> STRIKES.add(new Strike(payload)));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null) {
                STRIKES.clear();
                return;
            }
            if (client.isPaused()) return;
            for (Strike s : STRIKES) {
                s.age++;
                int t = s.age - BLAST;
                if (client.player != null && t >= 0 && t < 16) {
                    // camera shake that fades out
                    float power = (16 - t) * 0.12f * (t % 2 == 0 ? 1 : -1);
                    client.player.setXRot(client.player.getXRot() + power);
                    client.player.setYRot(client.player.getYRot() + power * 0.6f);
                }
            }
            STRIKES.removeIf(s -> s.age > END);
        });

        // darkness before the hit, then a white flash
        HudRenderCallback.EVENT.register((graphics, delta) -> {
            for (Strike s : STRIKES) {
                int color = 0;
                if (s.age >= DARK && s.age < BLAST) {
                    color = 0xA0000010;
                } else if (s.age >= BLAST && s.age < BLAST + 10) {
                    color = ((BLAST + 10 - s.age) * 22 << 24) | WHITE;
                }
                if (color != 0) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), color);
            }
        });

        WorldRenderEvents.AFTER_TRANSLUCENT.register(this::render);
    }

    private void render(WorldRenderContext context) {
        if (STRIKES.isEmpty() || context.consumers() == null || context.matrixStack() == null) return;
        out = context.consumers().getBuffer(RenderType.lightning());
        pose = context.matrixStack().last().pose();
        cam = context.camera().getPosition();
        for (Strike s : STRIKES) draw(s);
        if (context.consumers() instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(RenderType.lightning());
        }
    }

    private void draw(Strike s) {
        Vec3 c = s.data.center();
        Vec3 ground = new Vec3(c.x, s.data.ground() + 0.15, c.z);
        Vec3 sky = c.add(0, 18, 0);
        double age = s.age;

        if (s.age < BLAST) {
            double grow = Math.min(1, age / 20);
            double squeeze = s.age < PULL ? 1 : Math.max(0.1, 1 - (age - PULL) / (BLAST - PULL));
            // giant seal in the sky
            ring(sky, 16 * grow * squeeze, age * 0.03, 48, GOLD, 0.35);
            ring(sky, 12 * grow * squeeze, -age * 0.05, 48, CYAN, 0.25);
            star(sky, 12 * grow * squeeze, age * 0.03, 7, 3, GOLD, 0.2);
            star(sky, 7 * grow * squeeze, -age * 0.06, 5, 2, WHITE, 0.15);
            // threads from every mob into one point
            List<Vec3> stars = s.data.stars();
            for (int i = 0; i < stars.size(); i++) {
                Vec3 p = stars.get(i).lerp(c, Math.max(0, (age - PULL) / (BLAST - PULL)));
                glow(p, c, CYAN, 0.12);
                glow(c, sky, VIOLET, 0.04);
                ring(p, 0.8, age * 0.2, 6, WHITE, 0.08);
            }
            // collapsing core
            ring(c, 5 * squeeze, age * 0.2, 24, VIOLET, 0.3);
            ring(c, 3 * squeeze, -age * 0.3, 24, CYAN, 0.2);
        } else {
            double t = age - BLAST;
            double fade = Math.max(0, 1 - t / (END - BLAST));
            double width = 4.5 * fade * (1 + 0.12 * Math.sin(age * 2.5));
            // the pillar
            Vec3 top = c.add(0, 90, 0);
            beam(ground, top, width * 2.2, VIOLET, 50 * fade);
            beam(ground, top, width * 1.3, CYAN, 110 * fade);
            beam(ground, top, width * 0.6, WHITE, 230 * fade);
            // spiralling lightning around it
            for (int arm = 0; arm < 3; arm++) {
                Vec3 last = null;
                for (int i = 0; i <= 30; i++) {
                    double a = i * 0.55 + age * 0.5 + arm * 2.094;
                    double r = width * 1.4 + Math.sin(i * 7.3 + age * 3) * 0.6;
                    Vec3 p = ground.add(Math.cos(a) * r, i * 1.1, Math.sin(a) * r);
                    if (last != null) glow(last, p, GOLD, 0.18 * fade);
                    last = p;
                }
            }
            // shockwaves along the ground
            ring(ground, t * 1.4, 0, 56, WHITE, 0.9 * fade);
            ring(ground.add(0, 0.6, 0), t * 1.0, 0, 56, CYAN, 0.6 * fade);
            ring(sky, 16 + t * 1.8, age * 0.03, 56, GOLD, 0.6 * fade);
        }
    }

    private void ring(Vec3 center, double radius, double spin, int sides, int color, double width) {
        star(center, radius, spin, sides, 1, color, width);
    }

    /** Flat polygon (step 1) or star (step 2+). */
    private void star(Vec3 center, double radius, double spin, int points, int step, int color, double width) {
        for (int i = 0; i < points; i++) {
            double a = spin + i * Math.PI * 2 / points;
            double b = spin + (i + step) * Math.PI * 2 / points;
            glow(center.add(Math.cos(a) * radius, 0, Math.sin(a) * radius),
                    center.add(Math.cos(b) * radius, 0, Math.sin(b) * radius), color, width);
        }
    }

    private void glow(Vec3 a, Vec3 b, int color, double width) {
        beam(a, b, width * 2.5, color, 90);
        beam(a, b, width * 0.7, WHITE, 220);
    }

    /** A ribbon that always turns towards the camera. */
    private void beam(Vec3 a, Vec3 b, double width, int color, double alpha) {
        if (width <= 0 || alpha < 1) return;
        Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5).subtract(cam)).normalize().scale(width);
        Vec3 p1 = a.add(side), p2 = a.subtract(side), p3 = b.subtract(side), p4 = b.add(side);
        int al = (int) Math.min(255, alpha);
        vertex(p1, color, al); vertex(p2, color, al); vertex(p3, color, al); vertex(p4, color, al);
        vertex(p4, color, al); vertex(p3, color, al); vertex(p2, color, al); vertex(p1, color, al);
    }

    private void vertex(Vec3 p, int color, int alpha) {
        out.addVertex(pose, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
                .setColor(color >> 16 & 255, color >> 8 & 255, color & 255, alpha);
    }
}
