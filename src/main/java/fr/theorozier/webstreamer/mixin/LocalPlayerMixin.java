package fr.theorozier.webstreamer.mixin;

import fr.theorozier.webstreamer.display.DisplayBlockEntity;
import fr.theorozier.webstreamer.display.DisplayBlockInteract;
import fr.theorozier.webstreamer.display.screen.DisplayBlockScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Lets the (side agnostic) display block ask the player to open its configuration screen without
 * the block itself ever touching client-only classes.
 */
@Environment(EnvType.CLIENT)
@Mixin(LocalPlayer.class)
public class LocalPlayerMixin implements DisplayBlockInteract {

    @Override
    public void openDisplayBlockScreen(DisplayBlockEntity blockEntity) {
        Minecraft.getInstance().gui.setScreen(new DisplayBlockScreen(blockEntity));
    }

}
