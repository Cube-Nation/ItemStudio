package de.cubenation.itemstudio.mixin;

import net.minecraft.client.searchtree.FullTextSearchTree;
import net.minecraft.client.searchtree.IdSearchTree;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Creative inventory and recipe book search: vanilla looks at the item ids only when the query has a colon
 * ("minecraft:diamond"), so in a non-English game "diamond" finds nothing. This adds the id matches to the name
 * matches for queries without a colon, a space counting as "_" ("diamond sword" finds diamond_sword).
 */
@Mixin(FullTextSearchTree.class)
public abstract class FullTextSearchTreeMixin<T> extends IdSearchTree<T> {
	private FullTextSearchTreeMixin(Function<T, Stream<Identifier>> ids, List<T> contents) {
		super(ids, contents);
	}

	@Inject(method = "searchPlainText", at = @At("RETURN"), cancellable = true)
	private void itemstudio$alsoSearchIds(String query, CallbackInfoReturnable<List<T>> cir) {
		if (!de.cubenation.itemstudio.ModConfig.get().enabled || !de.cubenation.itemstudio.ModConfig.get().idSearch) return;
		String path = query.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		if (path.isEmpty()) return;
		List<T> byId = this.identifierSearchTree.searchPath(path);
		if (byId.isEmpty()) return;
		Set<T> merged = new LinkedHashSet<>(cir.getReturnValue());
		merged.addAll(byId);
		List<T> out = new ArrayList<>(merged);
		// keep the creative tab's order, as vanilla does for its own merged results
		out.sort(this.additionOrder);
		cir.setReturnValue(out);
	}
}
