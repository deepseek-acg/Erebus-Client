package dev.erebus.client.mixin;

import dev.erebus.client.gui.ScreenFade;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * {@link ScreenFade}: wraps what is collected while a screen is faded. Items, text and models only become elements once
 * the frame is prepared, after the fade is over, so which of them belong to the screen is remembered until then.
 */
@Mixin(GuiRenderState.class)
public abstract class ScreenFadeMixin {
    @Unique private final Map<Object, Float> erebus$faded = new IdentityHashMap<>();
    /** The opacity of the item, text or model being turned into elements right now. */
    @Unique private float erebus$opacity = 1;

    @ModifyVariable(method = "addGuiElement", at = @At("HEAD"), argsOnly = true)
    private GuiElementRenderState erebus$fadeElement(GuiElementRenderState element) {
        return ScreenFade.faded(element, ScreenFade.opacity());
    }

    @Inject(method = "addItem", at = @At("HEAD"))
    private void erebus$rememberItem(GuiItemRenderState item, CallbackInfo ci) {
        erebus$remember(item);
    }

    @Inject(method = "addText", at = @At("HEAD"))
    private void erebus$rememberText(GuiTextRenderState text, CallbackInfo ci) {
        erebus$remember(text);
    }

    @Inject(method = "addPicturesInPictureState", at = @At("HEAD"))
    private void erebus$rememberModel(PictureInPictureRenderState model, CallbackInfo ci) {
        erebus$remember(model);
    }

    @ModifyVariable(method = "forEachItem", at = @At("HEAD"), argsOnly = true)
    private Consumer<GuiItemRenderState> erebus$fadeItems(Consumer<GuiItemRenderState> each) {
        return erebus$each(each);
    }

    @ModifyVariable(method = "forEachText", at = @At("HEAD"), argsOnly = true)
    private Consumer<GuiTextRenderState> erebus$fadeTexts(Consumer<GuiTextRenderState> each) {
        return erebus$each(each);
    }

    @ModifyVariable(method = "forEachPictureInPicture", at = @At("HEAD"), argsOnly = true)
    private Consumer<PictureInPictureRenderState> erebus$fadeModels(Consumer<PictureInPictureRenderState> each) {
        return erebus$each(each);
    }

    @ModifyArg(method = "addBlitToCurrentLayer", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/state/gui/GuiRenderState$Node;addGuiElement"
                    + "(Lnet/minecraft/client/renderer/state/gui/GuiElementRenderState;)V"))
    private GuiElementRenderState erebus$fadeBlit(GuiElementRenderState blit) {
        return ScreenFade.faded(blit, erebus$opacity);
    }

    @ModifyVariable(method = "addGlyphToCurrentLayer", at = @At("HEAD"), argsOnly = true)
    private GuiElementRenderState erebus$fadeGlyph(GuiElementRenderState glyph) {
        return ScreenFade.faded(glyph, erebus$opacity);
    }

    @Inject(method = "reset", at = @At("HEAD"))
    private void erebus$forget(CallbackInfo ci) {
        erebus$faded.clear();
    }

    @Unique
    private void erebus$remember(Object state) {
        if (ScreenFade.opacity() < 1) erebus$faded.put(state, ScreenFade.opacity());
    }

    @Unique
    private <T> Consumer<T> erebus$each(Consumer<T> each) {
        if (erebus$faded.isEmpty()) return each;
        return state -> {
            erebus$opacity = erebus$faded.getOrDefault(state, 1f);
            each.accept(state);
            erebus$opacity = 1;
        };
    }
}
