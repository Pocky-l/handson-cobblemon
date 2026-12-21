package com.pockyl.handson_cobblemon.mixin;

import com.pockyl.handson_cobblemon.client.ScreenDisplay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Tells the widgets a screen shown on a station's display made in its own {@code init} from those other mods added to it
 * afterwards (sorting buttons and the like on every container screen), so the display can show those too, whole and
 * clickable, instead of wherever they happen to fall ({@link ScreenDisplay#show}).
 */
@Mixin(Screen.class)
abstract class ScreenMixin implements ScreenDisplay.OwnWidgets {
    @Shadow
    @Final
    private List<GuiEventListener> children;

    @Unique
    private Set<GuiEventListener> handson_cobblemon$own;

    @Inject(method = "init(Lnet/minecraft/client/Minecraft;II)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;init()V", shift = At.Shift.AFTER))
    private void handson_cobblemon$noteOwnWidgets(Minecraft minecraft, int width, int height, CallbackInfo ci) {
        if (ScreenDisplay.initializing()) {
            Set<GuiEventListener> own = Collections.newSetFromMap(new IdentityHashMap<>());
            own.addAll(children);
            handson_cobblemon$own = own;
        }
    }

    @Override
    public List<AbstractWidget> handson_cobblemon$addedByOthers() {
        Set<GuiEventListener> own = handson_cobblemon$own;
        List<AbstractWidget> others = new ArrayList<>();
        if (own != null) {
            for (GuiEventListener child : children) {
                if (!own.contains(child) && child instanceof AbstractWidget widget) {
                    others.add(widget);
                }
            }
        }
        return others;
    }
}
