package com.example.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Expõe o atlas de sprites da HUD (campo privado `guiSprites`) para que possamos
 * consultar o TextureAtlasSprite de um ícone e ler seu UV manualmente — necessário
 * para espelhar sprites via UV em vez de via matriz (evita o quad ser cullado).
 */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {

    @Accessor("guiSprites")
    TextureAtlas hud$getGuiSprites();
}
