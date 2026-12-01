package dev.dusk.client.mixin;

import dev.dusk.client.render.HitboxEntity;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Hitboxes before 1.21.11: carries the entity to the hitbox pass (Combat Hitboxes' EntityRenderStateMixin). */
@Mixin(EntityRenderState.class)
public class HitboxStateMixin implements HitboxEntity {
    @Unique private Entity duskclient$hitboxEntity;

    @Override
    public void duskclient$setHitboxEntity(Entity entity) {
        this.duskclient$hitboxEntity = entity;
    }

    @Override
    public Entity duskclient$hitboxEntity() {
        return duskclient$hitboxEntity;
    }
}
