package dev.candycup.lifestealutils.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.candycup.lifestealutils.ItemClusterRenderStateDuck;
import dev.candycup.lifestealutils.api.LifestealAPI;
import dev.candycup.lifestealutils.event.LifestealUtilsEvents;
import dev.candycup.lifestealutils.event.LifestealUtilsEvents.ItemRenderEvent;

//? if > 1.21.8 {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
//? if >=26.1 {
/*import net.minecraft.client.renderer.state.level.CameraRenderState;
*///?} else if > 1.21.8 {
import net.minecraft.client.renderer.state.CameraRenderState;
//?}
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.world.entity.item.ItemEntity;
*///?}

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//? if >=26.3 {
/*import com.mojang.math.Axis;
*///?}

@Mixin(ItemEntityRenderer.class)
public class ItemRendererMixin {
    //? if > 1.21.8 {

    @Inject(
            //? if >=26.1 {
            /*method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            *///?} else {
            method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
            //?}
            at = @At(
                    value = "INVOKE",
                    //? if >=26.3 {
                    /*target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotate(Lcom/mojang/math/Axis;F)V"
                    *///?} else {
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionfc;)V"
                    //?}
            ),
            cancellable = true
    )
    private void dispatchItemRenderEvent(
            ItemEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        if (!LifestealAPI.isOnLifestealNetwork()) return;

        ItemClusterRenderStateDuck duck = (ItemClusterRenderStateDuck) state;
        ItemStack itemStack = duck.lifestealutils$getItemStack();

        ItemRenderEvent event = new ItemRenderEvent(
                itemStack,
                poseStack,
                duck.lifestealutils$isRare()
        );

        LifestealUtilsEvents.ITEM_RENDER.invoker().onItemRender(event);

        if (event.isCancelled()) {
            ci.cancel();
        }
    }

    //?} else {

    /*@Unique
    private ItemEntity entity;

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
            at = @At("TAIL")
    )
    public void updateRenderState(
            ItemEntity itemEntity,
            ItemEntityRenderState itemEntityRenderState,
            float f,
            CallbackInfo ci
    ) {
        this.entity = itemEntity;
    }

    @Inject(
            method = "render(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionfc;)V"
            ),
            cancellable = true
    )
    private void dispatchItemRenderEvent(
            ItemEntityRenderState state,
            PoseStack poseStack,
            MultiBufferSource multiBufferSource,
            int i,
            CallbackInfo ci
    ) {
        ItemClusterRenderStateDuck duck = (ItemClusterRenderStateDuck) state;
        ItemStack itemStack = duck.lifestealutils$getItemStack();

        ItemRenderEvent event = new ItemRenderEvent(
                itemStack,
                poseStack,
                duck.lifestealutils$isRare()
        );

        LifestealUtilsEvents.ITEM_RENDER.invoker().onItemRender(event);

        if (event.isCancelled()) {
            ci.cancel();
        }
    }


    *///?}
}