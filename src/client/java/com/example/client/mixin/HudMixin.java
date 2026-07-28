package com.example.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudMixin {

    @Shadow abstract Player getCameraPlayer();
    @Shadow abstract LivingEntity getPlayerVehicleWithHealth();
    @Shadow abstract int getVehicleMaxHearts(LivingEntity vehicle);
    @Shadow abstract void extractHearts(GuiGraphicsExtractor graphics, Player player, int xLeft, int yLineBase, int healthRowHeight, int heartOffsetIndex, float maxHealth, int currentHealth, int oldHealth, int absorption, boolean blink);
    @Shadow abstract void extractFood(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight);

    @Inject(method = "extractPlayerHealth", at = @At("HEAD"), cancellable = true)
    private void customHudLayout(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        Player player = this.getCameraPlayer();
        if (player == null) return;

        ci.cancel();

        int currentHealth = Mth.ceil(player.getHealth());
        int xLeft = graphics.guiWidth() / 2 - 91;
        int xRight = graphics.guiWidth() / 2 + 91;
        int yLineBase = graphics.guiHeight() - 39;

        float maxHealth = Math.max((float) player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH), (float) currentHealth);
        int totalAbsorption = Mth.ceil(player.getAbsorptionAmount());
        int numHealthRows = Mth.ceil((maxHealth + (float) totalAbsorption) / 2.0F / 10.0F);
        int healthRowHeight = Math.max(10 - (numHealthRows - 2), 3);

        int heartOffsetIndex = -1;
        if (player.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION)) {
            heartOffsetIndex = ((Hud)(Object)this).getGuiTicks() % Mth.ceil(maxHealth + 5.0F);
        }

        // 1. ARMADURA CORRIGIDA na direita (texturas no sentido correto Vanilla)
        renderCustomArmor(graphics, player, yLineBase, xRight);

        // 2. VIDA na esquerda (xLeft)
        this.extractHearts(graphics, player, xLeft, yLineBase, healthRowHeight, heartOffsetIndex, maxHealth, currentHealth, currentHealth, totalAbsorption, false);

        // 3. FOME DINÂMICA na direita
        LivingEntity vehicleWithHearts = this.getPlayerVehicleWithHealth();
        int vehicleHearts = this.getVehicleMaxHearts(vehicleWithHearts);
        if (vehicleHearts == 0) {
            int yLineFood = (player.getArmorValue() > 0) ? (yLineBase - 10) : yLineBase;
            this.extractFood(graphics, player, yLineFood, xRight);
        }

        // 4 e 5. OXIGÊNIO INVERTIDO na esquerda (acima da vida)
        int yLineAirLeft = yLineBase - (numHealthRows * healthRowHeight);
        renderCustomAir(graphics, player, yLineAirLeft, xLeft);
    }

    /**
     * Renderização de armadura no sentido correto (Vanilla orientation)
     */
    private void renderCustomArmor(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight) {
        int armor = player.getArmorValue();
        if (armor <= 0) return;

        Identifier ARMOR_FULL = Identifier.withDefaultNamespace("hud/armor_full");
        Identifier ARMOR_HALF = Identifier.withDefaultNamespace("hud/armor_half");
        Identifier ARMOR_EMPTY = Identifier.withDefaultNamespace("hud/armor_empty");

        // Desenha no sentido padrão (esquerda para a direita dentro do bloco da direita)
        int startX = xRight - 81;

        for (int i = 0; i < 10; ++i) {
            int xo = startX + i * 8;
            if (i * 2 + 1 < armor) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ARMOR_FULL, xo, yLineBase, 9, 9);
            } else if (i * 2 + 1 == armor) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ARMOR_HALF, xo, yLineBase, 9, 9);
            } else {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ARMOR_EMPTY, xo, yLineBase, 9, 9);
            }
        }
    }

    /**
     * Renderização do Oxigênio Invertido (Alinhado à esquerda, estoura da direita para a esquerda)
     */
    private void renderCustomAir(GuiGraphicsExtractor graphics, Player player, int yLineAir, int xLeft) {
        int maxAir = player.getMaxAirSupply();
        int currentAir = Math.clamp((long) player.getAirSupply(), 0, maxAir);
        boolean isUnderWater = player.isEyeInFluid(FluidTags.WATER);

        if (isUnderWater || currentAir < maxAir) {
            Identifier AIR = Identifier.withDefaultNamespace("hud/air");
            Identifier AIR_POPPING = Identifier.withDefaultNamespace("hud/air_bursting");
            Identifier AIR_EMPTY = Identifier.withDefaultNamespace("hud/air_empty");

            int fullBubbles = Mth.ceil((float) ((currentAir - 2) * 10) / (float) maxAir);
            int poppingPosition = Mth.ceil((float) (currentAir * 10) / (float) maxAir);

            for (int i = 0; i < 10; ++i) {
                int xo = xLeft + i * 8;
                int bubbleIndex = i + 1;

                if (bubbleIndex <= fullBubbles) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, AIR, xo, yLineAir, 9, 9);
                } else if (bubbleIndex == poppingPosition && isUnderWater) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, AIR_POPPING, xo, yLineAir, 9, 9);
                } else {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, AIR_EMPTY, xo, yLineAir, 9, 9);
                }
            }
        }
    }
}