package de.cubenation.itemstudio.ui;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.UseCooldown;
import net.minecraft.world.item.component.UseEffects;

import java.util.Optional;

/** Form rows of setups for items that are held in use: how the player moves meanwhile (use_effects) and the pause afterwards (use_cooldown). */
final class WhileUsing {
	private double speed = UseEffects.DEFAULT.speedMultiplier();
	private boolean sprint = UseEffects.DEFAULT.canSprint();
	private double cooldown;

	void load(ItemStack s) {
		UseEffects effects = s.getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
		speed = effects.speedMultiplier();
		sprint = effects.canSprint();
		UseCooldown pause = s.get(DataComponents.USE_COOLDOWN);
		cooldown = pause == null ? 0 : pause.seconds();
	}

	/** @param doing e.g. "eating" */
	void buildMovement(FormBuilder form, String doing) {
		form.number("Speed multiplier", "Movement speed while " + doing + " (normal: 0.2, spears: 1 = not slowed down).", speed, 0, 1, 0.1, false, v -> speed = v);
		form.toggle("Can sprint", "Allow sprinting while " + doing + ".", sprint, v -> sprint = v);
	}

	/** @param doing e.g. "eating" */
	void buildCooldown(FormBuilder form, String doing) {
		form.number("Cooldown (s)", "Seconds after " + doing + " until it can be used again (ender pearl: 1). 0 = none.", cooldown, 0, 3600, 0.5, false, v -> cooldown = v);
	}

	void applyMovement(ItemStack s) {
		UseEffects old = s.getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
		UseEffects now = new UseEffects(sprint, old.interactVibrations(), (float) speed);
		if (now.equals(old)) return;
		s.set(DataComponents.USE_EFFECTS, now);
	}

	void applyCooldown(ItemStack s) {
		UseCooldown old = s.get(DataComponents.USE_COOLDOWN);
		if (cooldown <= 0) s.remove(DataComponents.USE_COOLDOWN);
		else if (old == null || old.seconds() != (float) cooldown) {
			s.set(DataComponents.USE_COOLDOWN, new UseCooldown((float) cooldown, old == null ? Optional.empty() : old.cooldownGroup()));
		}
	}
}
