package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.client.gui.pc.GrabbedStorageSlot;
import com.cobblemon.mod.common.client.gui.pc.StorageSlot;
import com.pockyl.handson_cobblemon.client.ScreenDisplay;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Pokemon Cobblemon's PC carries on the cursor is drawn at the cursor's whole GUI pixel. On a station's display one GUI
 * pixel is several pixels of the window, so a slow cursor left it stepping behind; there it is moved by the rest of the
 * cursor's pixel and follows it smoothly. Elsewhere nothing changes.
 */
@Mixin(StorageSlot.class)
abstract class PcGrabbedSlotMixin {
    @Inject(method = "renderSlot", at = @At("HEAD"), remap = false, require = 0)
    private void handson_cobblemon$smoothStart(GuiGraphics context, int x, int y, float partialTicks, CallbackInfo ci) {
        float[] rest = handson_cobblemon$rest();
        if (rest != null) {
            context.pose().pushPose();
            context.pose().translate(rest[0], rest[1], 0.0F);
        }
    }

    @Inject(method = "renderSlot", at = @At("RETURN"), remap = false, require = 0)
    private void handson_cobblemon$smoothEnd(GuiGraphics context, int x, int y, float partialTicks, CallbackInfo ci) {
        if (handson_cobblemon$rest() != null) {
            context.pose().popPose();
        }
    }

    @Unique
    private float[] handson_cobblemon$rest() {
        return (Object) this instanceof GrabbedStorageSlot ? ScreenDisplay.cursorRest() : null;
    }
}
