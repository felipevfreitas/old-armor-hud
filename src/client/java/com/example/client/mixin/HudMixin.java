package com.example.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudMixin {

    // --- TEXTURAS ---
    private static final Identifier ARMOR_FULL = Identifier.withDefaultNamespace("hud/armor_full");
    private static final Identifier ARMOR_HALF = Identifier.withDefaultNamespace("hud/armor_half");
    private static final Identifier ARMOR_EMPTY = Identifier.withDefaultNamespace("hud/armor_empty");

    private static final Identifier AIR = Identifier.withDefaultNamespace("hud/air");
    private static final Identifier AIR_POPPING = Identifier.withDefaultNamespace("hud/air_bursting");
    private static final Identifier AIR_EMPTY = Identifier.withDefaultNamespace("hud/air_empty");

    // --- SHADOWS DA HUD VANILLA ---
    @Shadow private int lastHealth;
    @Shadow private long healthBlinkTime;
    @Shadow private long lastHealthTime;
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

        Hud hudInstance = (Hud) (Object) this;
        int guiTicks = hudInstance.getGuiTicks();
        int currentHealth = Mth.ceil(player.getHealth());

        // LÓGICA MANUAL DE ATUALIZAÇÃO DO PISCAR (BLINK/FLASH)
        // Se a vida mudou desde o último tick, calcula a duração do piscar
        if (currentHealth < this.lastHealth && player.invulnerableTime > 0) {
            this.lastHealthTime = System.currentTimeMillis();
            this.healthBlinkTime = guiTicks + 20;
        } else if (currentHealth > this.lastHealth && player.invulnerableTime > 0) {
            this.lastHealthTime = System.currentTimeMillis();
            this.healthBlinkTime = guiTicks + 10;
        }

        if (System.currentTimeMillis() - this.lastHealthTime > 1000L) {
            this.lastHealth = currentHealth;
        }

        boolean blink = this.healthBlinkTime > (long) guiTicks && (this.healthBlinkTime - (long) guiTicks) / 3L % 2L == 1L;

        // Posições base da HUD
        int xLeft = graphics.guiWidth() / 2 - 91;
        int xRight = graphics.guiWidth() / 2 + 91;
        int yLineBase = graphics.guiHeight() - 39;

        // Cálculos de Vida e Absorção
        float maxHealth = Math.max((float) player.getAttributeValue(Attributes.MAX_HEALTH), (float) currentHealth);
        int totalAbsorption = Mth.ceil(player.getAbsorptionAmount());

        int numHealthRows = Mth.ceil((maxHealth + (float) totalAbsorption) / 2.0F / 10.0F);
        int healthRowHeight = Math.max(10 - (numHealthRows - 2), 3);

        int heartOffsetIndex = -1;
        if (player.hasEffect(MobEffects.REGENERATION)) {
            heartOffsetIndex = guiTicks % Mth.ceil(maxHealth + 5.0F);
        }

        // 1. Armadura na direita
        renderCustomArmor(graphics, player, yLineBase, xRight);

        // 2. Vida na esquerda (com suporte a blink e estado do ultimo tick)
        this.extractHearts(graphics, player, xLeft, yLineBase, healthRowHeight, heartOffsetIndex, maxHealth, currentHealth, this.lastHealth, totalAbsorption, blink);

        // Atualiza a vida antiga para o próximo tick após a renderização
        this.lastHealth = currentHealth;

        // 3. Fome Dinâmica na direita
        if (this.getVehicleMaxHearts(this.getPlayerVehicleWithHealth()) == 0) {
            int yLineFood = (player.getArmorValue() > 0) ? (yLineBase - 10) : yLineBase;
            this.extractFood(graphics, player, yLineFood, xRight);
        }

        // 4. Oxigênio Invertido na esquerda
        int yLineAirLeft = yLineBase - (numHealthRows * healthRowHeight);
        renderCustomAir(graphics, player, yLineAirLeft, xLeft);
    }

    /**
     * Renderização de armadura na direita (sem espelhar textura)
     */
    private void renderCustomArmor(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight) {
        int armor = player.getArmorValue();
        if (armor <= 0) return;

        int startX = xRight - 81;

        for (int i = 0; i < 10; ++i) {
            int xo = startX + i * 8;
            Identifier texture = (i * 2 + 1 < armor) ? ARMOR_FULL
                    : (i * 2 + 1 == armor) ? ARMOR_HALF
                    : ARMOR_EMPTY;

            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, texture, xo, yLineBase, 9, 9);
        }
    }

    /**
     * Renderização de oxigênio na esquerda
     */
    private void renderCustomAir(GuiGraphicsExtractor graphics, Player player, int yLineAir, int xLeft) {
        int maxAir = player.getMaxAirSupply();
        int currentAir = Math.clamp((long) player.getAirSupply(), 0, maxAir);
        boolean isUnderWater = player.isEyeInFluid(FluidTags.WATER);

        if (!isUnderWater && currentAir >= maxAir) return;

        int fullBubbles = Mth.ceil((float) ((currentAir - 2) * 10) / (float) maxAir);
        int poppingPosition = Mth.ceil((float) (currentAir * 10) / (float) maxAir);

        for (int i = 0; i < 10; ++i) {
            int xo = xLeft + i * 8;
            int bubbleIndex = i + 1;

            Identifier texture = (bubbleIndex <= fullBubbles) ? AIR
                    : (bubbleIndex == poppingPosition && isUnderWater) ? AIR_POPPING
                    : AIR_EMPTY;

            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, texture, xo, yLineAir, 9, 9);
        }
    }
}