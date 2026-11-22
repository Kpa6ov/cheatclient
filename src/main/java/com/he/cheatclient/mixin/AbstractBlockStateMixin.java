package com.he.cheatclient.mixin;

import com.he.cheatclient.module.world.XRay;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractBlock.AbstractBlockState.class)
public class AbstractBlockStateMixin {
    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void cheatclient$renderType(CallbackInfoReturnable<BlockRenderType> info) {
        XRay xray = XRay.INSTANCE;
        if (xray == null || !xray.isEnabled()) {
            return;
        }
        AbstractBlock.AbstractBlockState state = (AbstractBlock.AbstractBlockState) (Object) this;
        if (!xray.isVisible(state.getBlock())) {
            info.setReturnValue(BlockRenderType.INVISIBLE);
        }
    }

    @Inject(method = "isOpaque", at = @At("HEAD"), cancellable = true)
    private void cheatclient$opaque(CallbackInfoReturnable<Boolean> info) {
        XRay xray = XRay.INSTANCE;
        if (xray != null && xray.isEnabled()) {
            info.setReturnValue(false);
        }
    }

    @Inject(method = "isOpaqueFullCube", at = @At("HEAD"), cancellable = true)
    private void cheatclient$opaqueFullCube(CallbackInfoReturnable<Boolean> info) {
        XRay xray = XRay.INSTANCE;
        if (xray != null && xray.isEnabled()) {
            info.setReturnValue(false);
        }
    }

    @Inject(method = "isSideInvisible", at = @At("HEAD"), cancellable = true)
    private void cheatclient$sideInvisible(BlockState state, Direction direction,
                                           CallbackInfoReturnable<Boolean> info) {
        XRay xray = XRay.INSTANCE;
        if (xray != null && xray.isEnabled()) {
            info.setReturnValue(false);
        }
    }

    @Inject(method = "getCullingFace", at = @At("HEAD"), cancellable = true)
    private void cheatclient$cullingFace(Direction direction, CallbackInfoReturnable<VoxelShape> info) {
        XRay xray = XRay.INSTANCE;
        if (xray != null && xray.isEnabled()) {
            info.setReturnValue(VoxelShapes.empty());
        }
    }
}
