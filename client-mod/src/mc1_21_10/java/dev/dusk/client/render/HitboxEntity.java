package dev.dusk.client.render;

import net.minecraft.world.entity.Entity;

/**
 * The entity a render state's hitboxes were extracted from (see
 * HitboxStateMixin): the hitbox pass on 1.21.5–1.21.10 only gets the render
 * state, but the Hitboxes module colours and sizes by the entity itself.
 */
public interface HitboxEntity {
    void duskclient$setHitboxEntity(Entity entity);

    Entity duskclient$hitboxEntity();
}
