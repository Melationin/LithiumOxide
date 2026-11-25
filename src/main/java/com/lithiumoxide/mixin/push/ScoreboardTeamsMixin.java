package com.lithiumoxide.mixin.push;

import com.lithiumoxide.push.ScoreboardTeamsAccess;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Scoreboard.class)
public abstract class ScoreboardTeamsMixin implements ScoreboardTeamsAccess {
	@Shadow
	@Final
	private Object2ObjectMap<String, PlayerTeam> teamsByPlayer;

	@Override
	public boolean lithiumoxide$hasAnyPlayerTeams() {
		return !this.teamsByPlayer.isEmpty();
	}
}
