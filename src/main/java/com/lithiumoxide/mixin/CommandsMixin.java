package com.lithiumoxide.mixin;

import com.lithiumoxide.command.LithiumOxideCommand;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers the {@code /lithiumoxide} debug toggle command in {@link Commands}.
 * Only applied when {@code -Dlithiumoxide.debug=true} via {@link LithiumOxideMixinPlugin}.
 */
@Mixin(Commands.class)
public abstract class CommandsMixin {
	@Shadow
	@Final
	private CommandDispatcher<CommandSourceStack> dispatcher;

	@Inject(
			method = "<init>(Lnet/minecraft/commands/Commands$CommandSelection;Lnet/minecraft/commands/CommandBuildContext;)V",
			at = @At("RETURN")
	)
	private void lithiumoxide$registerCommands(
			Commands.CommandSelection selection,
			CommandBuildContext context,
			CallbackInfo ci
	) {
		LithiumOxideCommand.register(this.dispatcher);
	}
}
