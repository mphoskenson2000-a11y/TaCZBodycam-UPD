package com.mphoskenson.taczbodycam.compat;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

public class TaczBridge {
    private static Boolean taczLoaded = null;
    private static Class<?> iGunClass;
    private static Class<?> iGunOperatorClass;
    private static Method fromLivingEntityMethod;
    private static Method getSynReloadStateMethod;
    private static Method getSynIsAimingMethod;
    private static Method getSynAimingProgressMethod;
    private static Method getSynSprintTimeMethod;
    private static boolean reflectionFailed = false;

    public static boolean isTaczAvailable() {
        if (taczLoaded == null) {
            taczLoaded = ModList.get().isLoaded("tacz");
        }
        return taczLoaded;
    }

    private static void initReflection() {
        if (reflectionFailed || iGunClass != null) return;
        try {
            iGunClass = Class.forName("com.tacz.guns.api.item.IGun");
            iGunOperatorClass = Class.forName("com.tacz.guns.api.entity.IGunOperator");
            fromLivingEntityMethod = iGunOperatorClass.getMethod("fromLivingEntity", net.minecraft.world.entity.LivingEntity.class);
            getSynReloadStateMethod = iGunOperatorClass.getMethod("getSynReloadState");
            getSynIsAimingMethod = iGunOperatorClass.getMethod("getSynIsAiming");
            getSynAimingProgressMethod = iGunOperatorClass.getMethod("getSynAimingProgress");
            getSynSprintTimeMethod = iGunOperatorClass.getMethod("getSynSprintTime");
        } catch (Exception e) {
            reflectionFailed = true;
        }
    }

    public static boolean isHoldingTaczGun(Player player) {
        if (!isTaczAvailable() || player == null) return false;
        initReflection();
        if (reflectionFailed || iGunClass == null) return false;

        ItemStack mainHand = player.getMainHandItem();
        return !mainHand.isEmpty() && iGunClass.isInstance(mainHand.getItem());
    }

    /**
     * Возвращает true, если точка-прицел должна быть видна:
     * Оружие в руках, не перезаряжается, не осматривается, не убрано при беге и не в режиме прицела.
     */
    public static boolean shouldShowDynamicDot(Player player) {
        if (!isHoldingTaczGun(player)) return false;

        try {
            Object operator = fromLivingEntityMethod.invoke(null, player);
            if (operator == null) return false;

            // 1. Проверка перезарядки
            Object reloadState = getSynReloadStateMethod.invoke(operator);
            if (reloadState != null) {
                Method stateTypeMethod = reloadState.getClass().getMethod("getStateType");
                Object stateType = stateTypeMethod.invoke(reloadState);
                if (stateType != null && !stateType.toString().equals("NOT_RELOADING")) {
                    return false;
                }
            }

            // 2. Проверка полного прицеливания (ADS)
            float aimProgress = (float) getSynAimingProgressMethod.invoke(operator);
            if (aimProgress > 0.65f) {
                return false;
            }

            // 3. Проверка убирания оружия при спринте
            float sprintTime = (float) getSynSprintTimeMethod.invoke(operator);
            if (player.isSprinting() && sprintTime > 0.15f) {
                return false;
            }

            // 4. Проверка осмотра оружия (Inspect) через клиентский контроллер анимаций TaCZ
            if (isInspectingClient()) {
                return false;
            }

            return true;
        } catch (Exception e) {
            return true;
        }
    }

    private static boolean isInspectingClient() {
        try {
            Class<?> clientGunPackClass = Class.forName("com.tacz.guns.client.animation.statemachine.GunAnimationStateMachine");
            // Проверка через активный state machine контроллер клиента
            Class<?> iClientPlayerGunOperator = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
            net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null && iClientPlayerGunOperator.isInstance(player)) {
                Method isInspectingMethod = iClientPlayerGunOperator.getMethod("isInspecting");
                return (boolean) isInspectingMethod.invoke(player);
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static float getAimProgress(Player player) {
        if (!isHoldingTaczGun(player)) return 0f;
        try {
            Object operator = fromLivingEntityMethod.invoke(null, player);
            if (operator != null) {
                return (float) getSynAimingProgressMethod.invoke(operator);
            }
        } catch (Exception ignored) {
        }
        return 0f;
    }
}
