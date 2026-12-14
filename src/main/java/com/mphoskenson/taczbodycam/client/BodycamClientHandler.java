package com.mphoskenson.taczbodycam.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mphoskenson.taczbodycam.TaczBodycamMod;
import com.mphoskenson.taczbodycam.compat.TaczBridge;
import com.mphoskenson.taczbodycam.physics.SpringDamper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@EventBusSubscriber(modid = TaczBodycamMod.MODID, value = Dist.CLIENT)
public class BodycamClientHandler {

    private static final ResourceLocation SHADER_LOCATION =
            ResourceLocation.fromNamespaceAndPath(TaczBodycamMod.MODID, "shaders/post/bodycam.json");

    private static PostChain bodycamShader;
    private static int lastWidth = -1;
    private static int lastHeight = -1;
    private static long lastFrameTime = System.nanoTime();
    private static float totalTime = 0f;

    private static final SpringDamper bodyRollSpring = new SpringDamper(140f, 14f);
    private static final SpringDamper bodyPitchSpring = new SpringDamper(130f, 13f);
    private static final SpringDamper landingSpring = new SpringDamper(180f, 12f);

    private static final SpringDamper handYawSway = new SpringDamper(110f, 11f);
    private static final SpringDamper handPitchSway = new SpringDamper(110f, 11f);
    private static final SpringDamper handRollSway = new SpringDamper(120f, 12f);
    private static final SpringDamper handBobX = new SpringDamper(160f, 14f);
    private static final SpringDamper handBobY = new SpringDamper(160f, 14f);

    private static float prevYaw = 0f;
    private static float prevPitch = 0f;
    private static boolean wasOnGround = true;
    private static float walkPhase = 0f;

    private static float dotScreenX = -1f;
    private static float dotScreenY = -1f;
    private static boolean dotVisible = false;

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        long now = System.nanoTime();
        float dt = (now - lastFrameTime) / 1_000_000_000.0f;
        lastFrameTime = now;
        if (dt <= 0f || dt > 0.2f) dt = 0.016f;
        totalTime += dt;

        float currentYaw = player.getViewYRot((float) event.getPartialTick());
        float currentPitch = player.getViewXRot((float) event.getPartialTick());

        float deltaYaw = Mth.wrapDegrees(currentYaw - prevYaw);
        float deltaPitch = currentPitch - prevPitch;
        prevYaw = currentYaw;
        prevPitch = currentPitch;

        Vec3 vel = player.getDeltaMovement();
        float yawRad = (float) Math.toRadians(currentYaw);
        double forwardSpeed = -vel.x * Math.sin(yawRad) + vel.z * Math.cos(yawRad);
        double strafeSpeed = vel.x * Math.cos(yawRad) + vel.z * Math.sin(yawRad);
        double horizontalSpeed = Math.hypot(vel.x, vel.z);

        if (player.onGround() && !wasOnGround && vel.y < -0.1) {
            landingSpring.addImpulse((float) Math.max(-18.0, vel.y * 22.0));
        }
        wasOnGround = player.onGround();

        if (player.onGround() && horizontalSpeed > 0.02) {
            float freq = player.isSprinting() ? 14.5f : 10.5f;
            walkPhase += dt * freq * (float) Math.min(1.5, horizontalSpeed * 6.0);
        } else {
            walkPhase += dt * 1.8f;
        }

        float moveMult = player.onGround() ? (float) Math.min(1.3, horizontalSpeed * 5.0) : 0.15f;
        float aimDamp = 1.0f - (TaczBridge.getAimProgress(player) * 0.7f);

        float targetBodyRoll = (float) (-strafeSpeed * 18.0f - deltaYaw * 0.14f) * aimDamp
                + Mth.sin(walkPhase) * 1.15f * moveMult * aimDamp;
        float targetBodyPitch = (float) (forwardSpeed * 6.5f) * aimDamp
                + Math.abs(Mth.cos(walkPhase)) * 0.85f * moveMult * aimDamp
                + Mth.sin(totalTime * 1.6f) * 0.22f * aimDamp;

        bodyRollSpring.setTarget(Mth.clamp(targetBodyRoll, -8.5f, 8.5f));
        bodyPitchSpring.setTarget(Mth.clamp(targetBodyPitch, -6.0f, 6.0f));
        landingSpring.setTarget(0f);

        bodyRollSpring.update(dt);
        bodyPitchSpring.update(dt);
        landingSpring.update(dt);

        float weaponWeight = TaczBridge.isHoldingTaczGun(player) ? 1.25f : 1.0f;
        handYawSway.setTarget(Mth.clamp(-deltaYaw * 0.42f * weaponWeight * aimDamp, -14f, 14f));
        handPitchSway.setTarget(Mth.clamp(-deltaPitch * 0.38f * weaponWeight * aimDamp, -12f, 12f));
        handRollSway.setTarget(Mth.clamp((float) (-strafeSpeed * 24f - deltaYaw * 0.25f) * aimDamp, -15f, 15f));

        handBobX.setTarget(Mth.cos(walkPhase) * 0.032f * moveMult * aimDamp);
        handBobY.setTarget(Math.abs(Mth.sin(walkPhase)) * -0.026f * moveMult * aimDamp + landingSpring.getValue() * 0.008f);

        handYawSway.update(dt);
        handPitchSway.update(dt);
        handRollSway.update(dt);
        handBobX.update(dt);
        handBobY.update(dt);

        event.setRoll(event.getRoll() + bodyRollSpring.getValue());
        event.setPitch(event.getPitch() + bodyPitchSpring.getValue() - landingSpring.getValue() * 0.45f);
    }    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        PoseStack poseStack = event.getPoseStack();

        float swayYaw = handYawSway.getValue();
        float swayPitch = handPitchSway.getValue();
        float swayRoll = handRollSway.getValue();
        float bobX = handBobX.getValue();
        float bobY = handBobY.getValue();

        poseStack.translate(bobX - swayYaw * 0.0045f, bobY + swayPitch * 0.0045f, 0f);
        poseStack.mulPose(Axis.YP.rotationDegrees(swayYaw * 0.85f));
        poseStack.mulPose(Axis.XP.rotationDegrees(swayPitch * 0.85f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(swayRoll * 0.9f));

        if (TaczBridge.shouldShowDynamicDot(player)) {
            updateMuzzleScreenProjection(mc, swayYaw, swayPitch, bobX, bobY);
            dotVisible = true;
        } else {
            dotVisible = false;
        }
    }

    private static void updateMuzzleScreenProjection(Minecraft mc, float swayYaw, float swayPitch, float bobX, float bobY) {
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();

        double fov = mc.options.fov().get();
        double fovRad = Math.toRadians(fov);
        double focalLength = (height / 2.0) / Math.tan(fovRad / 2.0);

        double offsetX = Math.tan(Math.toRadians(-swayYaw * 0.85)) * focalLength + (bobX * 180.0);
        double offsetY = Math.tan(Math.toRadians(swayPitch * 0.85)) * focalLength - (bobY * 180.0);

        dotScreenX = (float) (width / 2.0 + offsetX);
        dotScreenY = (float) (height / 2.0 + offsetY);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        int width = mc.getWindow().getWidth();
        int height = mc.getWindow().getHeight();

        try {
            if (bodycamShader == null || width != lastWidth || height != lastHeight) {
                if (bodycamShader != null) {
                    bodycamShader.close();
                }
                bodycamShader = new PostChain(
                        mc.getTextureManager(),
                        mc.getResourceManager(),
                        mc.getMainRenderTarget(),
                        SHADER_LOCATION
                );
                bodycamShader.resize(width, height);
                lastWidth = width;
                lastHeight = height;
            }

            bodycamShader.setUniform("Time", totalTime);
            bodycamShader.process(event.getPartialTick().getGameTimeDeltaTicks());
            mc.getMainRenderTarget().bindWrite(false);
        } catch (Exception ignored) {
        }
    }

    @SubscribeEvent
    public static void onRenderCrosshair(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiLayerEvent.Post event) {
        if (!event.getName().equals(VanillaGuiLayers.CROSSHAIR)) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;

        GuiGraphics gui = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();

        if (dotVisible && dotScreenX >= 0 && dotScreenY >= 0) {
            int cx = Math.round(dotScreenX);
            int cy = Math.round(dotScreenY);

            gui.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0x88000000);
            gui.fill(cx, cy, cx + 1, cy + 1, 0xFFFFFFFF);
        }

        RenderSystem.enableBlend();
        String timeStr = LocalDateTime.now().format(DATE_FORMAT);
        String camTag = "AXON BODY 4  [1080P 60FPS]";
        String idTag = "UNIT: " + mc.player.getName().getString().toUpperCase();

        int textColor = 0xDDF0F4F8;
        int shadowColor = 0x99000000;

        int rightMargin = width - 12;
        int topMargin = 10;

        drawRightAlignedText(gui, mc, camTag, rightMargin, topMargin, textColor, shadowColor);
        drawRightAlignedText(gui, mc, timeStr, rightMargin, topMargin + 11, textColor, shadowColor);
        drawRightAlignedText(gui, mc, idTag, rightMargin, topMargin + 22, 0xAAFFFFFF, shadowColor);

        boolean blink = ((int) (totalTime * 2.0f)) % 2 == 0;
        int recColor = blink ? 0xFFFF2A2A : 0x66FF2A2A;
        int camWidth = mc.font.width(camTag);
        gui.fill(rightMargin - camWidth - 10, topMargin + 2, rightMargin - camWidth - 4, topMargin + 8, recColor);
    }

    private static void drawRightAlignedText(GuiGraphics gui, Minecraft mc, String text, int rightX, int y, int color, int bgColor) {
        int textWidth = mc.font.width(text);
        int x = rightX - textWidth;
        gui.fill(x - 3, y - 1, rightX + 2, y + 9, bgColor);
        gui.drawString(mc.font, text, x, y, color, false);
    }
}
