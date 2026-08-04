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
    @Shadow private int tickCount;
    @Shadow private int lastHealth;
    @Shadow private long healthBlinkTime;
    @Shadow private long lastHealthTime;

    @Shadow abstract Player getCameraPlayer();
    @Shadow abstract LivingEntity getPlayerVehicleWithHealth();
    @Shadow abstract int getVehicleMaxHearts(LivingEntity vehicle);
    @Shadow abstract void extractHearts(GuiGraphicsExtractor graphics, Player player, int xLeft, int yLineBase, int healthRowHeight, int heartOffsetIndex, float maxHealth, int currentHealth, int oldHealth, int absorption, boolean blink);
    @Shadow abstract void extractFood(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight);
    @Shadow abstract void extractVehicleHealth(GuiGraphicsExtractor graphics);

    // Controle para permitir renderizar o cavalo APENAS quando for a nossa chamada customizada
    private boolean isCustomVehicleRender = false;

    /**
     * Cancela a chamada nativa automática do Vanilla para evitar duplicidade,
     * mas deixa passar quando for a nossa renderização controlada.
     */
    @Inject(method = "extractVehicleHealth(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
    private void cancelVanillaVehicleHealth(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!this.isCustomVehicleRender) {
            ci.cancel();
        }
    }

    @Inject(method = "extractPlayerHealth", at = @At("HEAD"), cancellable = true)
    private void customHudLayout(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        Player player = this.getCameraPlayer();
        if (player == null) return;

        ci.cancel();

        int currentHealth = Mth.ceil(player.getHealth());

        // LÓGICA DE ATUALIZAÇÃO DO PISCAR (BLINK/FLASH)
        if (currentHealth < this.lastHealth && player.invulnerableTime > 0) {
            this.lastHealthTime = System.currentTimeMillis();
            this.healthBlinkTime = (long)(this.tickCount + 20);
        } else if (currentHealth > this.lastHealth && player.invulnerableTime > 0) {
            this.lastHealthTime = System.currentTimeMillis();
            this.healthBlinkTime = (long)(this.tickCount + 10);
        }

        if (System.currentTimeMillis() - this.lastHealthTime > 1000L) {
            this.lastHealth = currentHealth;
        }

        boolean blink = this.healthBlinkTime > (long)this.tickCount && (this.healthBlinkTime - (long)this.tickCount) / 3L % 2L == 1L;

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
            heartOffsetIndex = this.tickCount % Mth.ceil(maxHealth + 5.0F);
        }

        // 1. Armadura na direita
        renderCustomArmor(graphics, player, yLineBase, xRight);

        // 2. Vida do Jogador na esquerda
        this.extractHearts(graphics, player, xLeft, yLineBase, healthRowHeight, heartOffsetIndex, maxHealth, currentHealth, this.lastHealth, totalAbsorption, blink);

        // Atualiza a vida antiga para o próximo tick após a renderização
        this.lastHealth = currentHealth;

        // 3. Fome vs Vida do Veículo na direita
        LivingEntity vehicleWithHearts = this.getPlayerVehicleWithHealth();
        int vehicleHearts = this.getVehicleMaxHearts(vehicleWithHearts);

        if (vehicleHearts == 0) {
            // Se NÃO estiver em montaria: desenha a FOME (desce 10px se tiver armadura)
            int yLineFood = (player.getArmorValue() > 0) ? (yLineBase - 10) : yLineBase;
            this.extractFood(graphics, player, yLineFood, xRight);
        } else {
            // Se ESTIVER em montaria: ativa a permissão para renderizar a vida do cavalo
            this.isCustomVehicleRender = true;
            if (player.getArmorValue() > 0) {
                // Se tiver armadura, sobe a matriz da tela em 10px para renderizar acima dela
                graphics.pose().pushMatrix();
                graphics.pose().translate(0.0F, -10.0F);
                this.extractVehicleHealth(graphics);
                graphics.pose().popMatrix();
            } else {
                this.extractVehicleHealth(graphics);
            }
            this.isCustomVehicleRender = false;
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