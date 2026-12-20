package de.cubenation.itemstudio.ui;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Looks up a player profile (name or UUID) at Mojang, including the signed skin texture, with the game's own
 * cached resolver. The lookup runs off-thread; the result is delivered on the client thread.
 */
public final class ProfileFetcher {
	private ProfileFetcher() {
	}

	public static void fetch(String nameOrUuid, Consumer<Optional<GameProfile>> done) {
		String v = nameOrUuid == null ? "" : nameOrUuid.trim();
		if (v.isEmpty()) {
			done.accept(Optional.empty());
			return;
		}
		UUID uuid = RichTextDocument.parseFlexibleUuid(v);
		Either<String, UUID> key = uuid != null ? Either.right(uuid) : Either.left(v);
		Minecraft mc = Minecraft.getInstance();
		CompletableFuture.supplyAsync(() -> mc.services().profileResolver().fetchByNameOrId(key), Util.nonCriticalIoPool())
			.whenComplete((result, error) -> mc.execute(() ->
				done.accept(error == null && result != null ? result : Optional.<GameProfile>empty())));
	}
}
