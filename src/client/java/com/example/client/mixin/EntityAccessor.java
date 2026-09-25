package com.example.client.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Expõe o campo privado `invulnerableTime` de Entity. Ele era acessível
 * diretamente até o Minecraft 26.2; na 26.3 passou a ser private, então
 * precisamos desse accessor para continuar lendo o valor no HudMixin.
 */
@Mixin(Entity.class)
public interface EntityAccessor {

    @Accessor("invulnerableTime")
    int hud$getInvulnerableTime();
}
