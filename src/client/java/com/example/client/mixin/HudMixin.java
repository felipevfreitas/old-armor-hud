package com.example.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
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

import java.util.function.IntFunction;

/**
 * Reorganiza a HUD vanilla:
 * - Armadura vai para a direita.
 * - Oxigênio vai para a esquerda (onde ficava a armadura) e sobe conforme
 *   a quantidade de linhas de vida aumenta.
 * - Fome e vida de montaria "reagem" à armadura: sobem 10px quando o
 *   jogador tem armadura equipada, e voltam ao local original quando não tem.
 */
@Mixin(Hud.class)
public abstract class HudMixin {

    // --- TEXTURAS ---
    private static final Identifier ARMOR_FULL = Identifier.withDefaultNamespace("hud/armor_full");
    private static final Identifier ARMOR_HALF = Identifier.withDefaultNamespace("hud/armor_half");
    private static final Identifier ARMOR_EMPTY = Identifier.withDefaultNamespace("hud/armor_empty");

    private static final Identifier AIR = Identifier.withDefaultNamespace("hud/air");
    private static final Identifier AIR_POPPING = Identifier.withDefaultNamespace("hud/air_bursting");
    private static final Identifier AIR_EMPTY = Identifier.withDefaultNamespace("hud/air_empty");

    // --- CONSTANTES DE LAYOUT ---
    private static final int ICONS_PER_ROW = 10;
    private static final int ICON_SPACING = 8;
    private static final int ICON_SIZE = 9;
    private static final int ARMOR_X_INSET = 81;
    private static final int ARMOR_ROW_OFFSET = 10; // deslocamento de fome/montaria quando há armadura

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

    // Permite que a chamada vanilla de extractVehicleHealth passe apenas quando disparada por nós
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
        boolean blink = updateHealthBlink(player, currentHealth);

        int xLeft = graphics.guiWidth() / 2 - 91;
        int xRight = graphics.guiWidth() / 2 + 91;
        int yLineBase = graphics.guiHeight() - 39;

        float maxHealth = Math.max((float) player.getAttributeValue(Attributes.MAX_HEALTH), (float) currentHealth);
        int totalAbsorption = Mth.ceil(player.getAbsorptionAmount());
        int numHealthRows = Mth.ceil((maxHealth + (float) totalAbsorption) / 2.0F / 10.0F);
        int healthRowHeight = Math.max(10 - (numHealthRows - 2), 3);

        int heartOffsetIndex = player.hasEffect(MobEffects.REGENERATION)
                ? this.tickCount % Mth.ceil(maxHealth + 5.0F)
                : -1;

        // 1. Armadura na direita
        renderArmor(graphics, player, yLineBase, xRight);

        // 2. Vida do jogador na esquerda
        this.extractHearts(graphics, player, xLeft, yLineBase, healthRowHeight, heartOffsetIndex, maxHealth, currentHealth, this.lastHealth, totalAbsorption, blink);
        this.lastHealth = currentHealth;

        // 3. Fome (sem montaria) ou vida da montaria (com montaria) na direita, reagindo à armadura
        renderFoodOrVehicle(graphics, player, yLineBase, xRight);

        // 4. Oxigênio na esquerda, subindo conforme o número de linhas de vida
        int yLineAir = yLineBase - (numHealthRows * healthRowHeight);
        renderAir(graphics, player, yLineAir, xLeft);
    }

    /**
     * Atualiza o estado de piscar (blink) da vida e retorna se deve piscar neste frame.
     */
    private boolean updateHealthBlink(Player player, int currentHealth) {
        boolean invulnerable = ((EntityAccessor) player).hud$getInvulnerableTime() > 0;

        if (currentHealth < this.lastHealth && invulnerable) {
            this.lastHealthTime = System.currentTimeMillis();
            this.healthBlinkTime = this.tickCount + 20L;
        } else if (currentHealth > this.lastHealth && invulnerable) {
            this.lastHealthTime = System.currentTimeMillis();
            this.healthBlinkTime = this.tickCount + 10L;
        }

        if (System.currentTimeMillis() - this.lastHealthTime > 1000L) {
            this.lastHealth = currentHealth;
        }

        return this.healthBlinkTime > this.tickCount && (this.healthBlinkTime - this.tickCount) / 3L % 2L == 1L;
    }

    /**
     * Deslocamento vertical aplicado à fome/montaria: sobe quando há armadura equipada.
     */
    private int armorRowOffset(Player player) {
        return player.getArmorValue() > 0 ? -ARMOR_ROW_OFFSET : 0;
    }

    /**
     * Decide entre desenhar a fome ou a vida da montaria, ambas reagindo à posição da armadura.
     */
    private void renderFoodOrVehicle(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight) {
        LivingEntity vehicle = this.getPlayerVehicleWithHealth();
        int vehicleHearts = this.getVehicleMaxHearts(vehicle);

        if (vehicleHearts == 0) {
            int yLineFood = yLineBase + armorRowOffset(player);
            this.extractFood(graphics, player, yLineFood, xRight);
        } else {
            renderShiftedIfArmored(graphics, player, () -> this.extractVehicleHealth(graphics));
        }
    }

    /**
     * Executa a renderização da vida da montaria deslocada 10px para cima quando há armadura,
     * garantindo que o cancelamento vanilla seja liberado apenas durante esta chamada.
     */
    private void renderShiftedIfArmored(GuiGraphicsExtractor graphics, Player player, Runnable render) {
        this.isCustomVehicleRender = true;
        int offset = armorRowOffset(player);

        if (offset != 0) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(0.0F, (float) offset);
            render.run();
            graphics.pose().popMatrix();
        } else {
            render.run();
        }

        this.isCustomVehicleRender = false;
    }

    /**
     * Um ícone a desenhar numa posição da barra: qual textura, e se deve ser espelhada
     * horizontalmente (usado pela meia-armadura, que não é simétrica).
     */
    private record IconSpec(Identifier texture, boolean mirrored) {
        static IconSpec of(Identifier texture) {
            return new IconSpec(texture, false);
        }
    }

    /**
     * Renderiza uma barra de 10 ícones espaçados horizontalmente, delegando a cada posição
     * qual textura desenhar (e se espelhada) a uma função (usado por armadura e oxigênio).
     */
    private void renderIconBar(GuiGraphicsExtractor graphics, int x, int y, IntFunction<IconSpec> iconAt) {
        for (int i = 0; i < ICONS_PER_ROW; i++) {
            IconSpec icon = iconAt.apply(i);
            if (icon == null || icon.texture() == null) continue;

            int xo = x + i * ICON_SPACING;

            if (icon.mirrored()) {
                blitMirroredSprite(graphics, icon.texture(), xo, y, ICON_SIZE, ICON_SIZE);
            } else {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, icon.texture(), xo, y, ICON_SIZE, ICON_SIZE);
            }
        }
    }

    /**
     * Desenha um sprite espelhado horizontalmente invertendo o UV de amostragem
     * (u0/u1 trocados), em vez de aplicar uma escala negativa na matriz de pose.
     * Espelhar via matriz inverte o determinante do quad e faz o back-face culling
     * da pipeline descartar o desenho; espelhar via UV mantém a geometria normal
     * (x0 < x1) e só troca o sentido em que a textura é lida, evitando o problema.
     */
    private void blitMirroredSprite(GuiGraphicsExtractor graphics, Identifier spriteId, int x, int y, int width, int height) {
        TextureAtlas guiSprites = ((GuiGraphicsExtractorAccessor) graphics).hud$getGuiSprites();
        TextureAtlasSprite sprite = guiSprites.getSprite(spriteId);

        graphics.blit(sprite.atlasLocation(), x, y, x + width, y + height,
                sprite.getU1(), sprite.getU0(), sprite.getV0(), sprite.getV1());
    }

    /**
     * Armadura na direita. A barra cresce da direita para a esquerda (índice invertido),
     * e o ícone de meia-armadura é espelhado para encostar corretamente nos ícones cheios.
     */
    private void renderArmor(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight) {
        int armor = player.getArmorValue();
        if (armor <= 0) return;

        int startX = xRight - ARMOR_X_INSET;

        renderIconBar(graphics, startX, yLineBase, i -> {
            int reversedIndex = ICONS_PER_ROW - 1 - i;
            int filled = reversedIndex * 2 + 1;

            if (filled < armor) return IconSpec.of(ARMOR_FULL);
            if (filled == armor) return new IconSpec(ARMOR_HALF, true);
            return IconSpec.of(ARMOR_EMPTY);
        });
    }

    /**
     * Oxigênio na esquerda.
     */
    private void renderAir(GuiGraphicsExtractor graphics, Player player, int yLineAir, int xLeft) {
        int maxAir = player.getMaxAirSupply();
        int currentAir = Math.clamp((long) player.getAirSupply(), 0, maxAir);
        boolean isUnderWater = player.isEyeInFluid(FluidTags.WATER);

        if (!isUnderWater && currentAir >= maxAir) return;

        int fullBubbles = Mth.ceil((float) ((currentAir - 2) * 10) / (float) maxAir);
        int poppingPosition = Mth.ceil((float) (currentAir * 10) / (float) maxAir);

        renderIconBar(graphics, xLeft, yLineAir, i -> {
            int bubbleIndex = i + 1;
            if (bubbleIndex <= fullBubbles) return IconSpec.of(AIR);
            if (bubbleIndex == poppingPosition && isUnderWater) return IconSpec.of(AIR_POPPING);
            return IconSpec.of(AIR_EMPTY);
        });
    }
}