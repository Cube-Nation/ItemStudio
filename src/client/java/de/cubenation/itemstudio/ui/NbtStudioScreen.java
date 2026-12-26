package de.cubenation.itemstudio.ui;

import de.cubenation.itemstudio.editor.RegistrySearchList;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * NBT tree studio for {@code custom_data}-like components.
 * <p>
 * Left: searchable tree; every row shows its type badge, key and a value preview. Click ▸/▾ (or double-click) to
 * expand, click a row to select it. Right: editor for the selected node — its type, rename (compound children),
 * live-validated value editing per type, "add child" with a type dropdown (compounds and lists), SNBT editing of any
 * node, copy and an explicit remove button.
 */
public class NbtStudioScreen extends Screen {
	private record TreeNode(String path, String parentPath, String key, Tag tag, Tag parentTag, int listIdx, int depth,
							boolean expandable, boolean expanded) {
	}

	/** All NBT value types with UI metadata. */
	private enum Kind {
		COMPOUND("compound", "{ }", "Compound", "Named children (key → value of any type).", 0xFFFBBF24),
		LIST("list", "[ ]", "List", "Ordered elements, normally all of the same type.", 0xFF38BDF8),
		STRING("string", "str", "String", "Text.", 0xFF4ADE80),
		BYTE("byte", "byte", "Byte", "Whole number -128 … 127. Also used for booleans (true = 1, false = 0).", 0xFF60A5FA),
		SHORT("short", "short", "Short", "Whole number -32768 … 32767.", 0xFF60A5FA),
		INT("int", "int", "Int", "Whole number -2147483648 … 2147483647.", 0xFF60A5FA),
		LONG("long", "long", "Long", "64-bit whole number.", 0xFF60A5FA),
		FLOAT("float", "float", "Float", "32-bit decimal number (about 7 significant digits).", 0xFFC084FC),
		DOUBLE("double", "dbl", "Double", "64-bit decimal number.", 0xFFC084FC),
		BYTE_ARRAY("byte_array", "b[ ]", "Byte array", "Array that can only hold bytes (-128 … 127).", 0xFFF472B6),
		INT_ARRAY("int_array", "i[ ]", "Int array", "Array that can only hold ints (e.g. UUIDs are 4 ints).", 0xFFF472B6),
		LONG_ARRAY("long_array", "l[ ]", "Long array", "Array that can only hold longs.", 0xFFF472B6);

		final String id;
		final String badge;
		final String label;
		final String description;
		final int color;

		Kind(String id, String badge, String label, String description, int color) {
			this.id = id;
			this.badge = badge;
			this.label = label;
			this.description = description;
			this.color = color;
		}

		boolean container() {
			return this == COMPOUND || this == LIST;
		}

		boolean array() {
			return this == BYTE_ARRAY || this == INT_ARRAY || this == LONG_ARRAY;
		}

		static Kind of(Tag t) {
			if (t instanceof CompoundTag) return COMPOUND;
			if (t instanceof ListTag) return LIST;
			if (t instanceof StringTag) return STRING;
			if (t instanceof ByteTag) return BYTE;
			if (t instanceof ShortTag) return SHORT;
			if (t instanceof IntTag) return INT;
			if (t instanceof LongTag) return LONG;
			if (t instanceof FloatTag) return FLOAT;
			if (t instanceof DoubleTag) return DOUBLE;
			if (t instanceof ByteArrayTag) return BYTE_ARRAY;
			if (t instanceof IntArrayTag) return INT_ARRAY;
			if (t instanceof LongArrayTag) return LONG_ARRAY;
			return null;
		}

		static Kind byId(String id) {
			for (Kind k : values()) {
				if (k.id.equals(id)) return k;
			}
			return null;
		}
	}

	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF3B82F6;
	private static final int COL_ACCENT_GREEN = 0xFF22C55E;
	private static final int COL_ACCENT_RED = 0xFFEF4444;
	private static final int COL_WARN = 0xFFFBBF24;
	private static final int ROW_H = 16;
	private static final Pattern SIMPLE_KEY = Pattern.compile("[A-Za-z0-9_\\-+]+");

	private final Screen parent;
	private final String titleText;
	private final Consumer<CompoundTag> onSave;
	private final CompoundTag rootTag;

	private final Set<String> expandedPaths = new HashSet<>();
	private final List<TreeNode> visibleNodes = new ArrayList<>();
	private String selectedPath = "root";
	private String searchQuery = "";
	private double treeScroll = 0;

	// Right-pane drafts (survive re-init while the same node stays selected)
	private boolean snbtMode = false;
	private String draftSnbt = null;
	private String draftNewKey = "";
	private String draftNewVal = "";
	private Kind draftNewKind = null;
	private String keyError = null;
	private String valueError = null;
	private String addError = null;
	private String snbtError = null;
	private String statusMsg = null;
	private long statusUntilMs = 0;

	private int panelX, panelY, panelW, panelH;
	private int leftX, leftY, leftW, leftH;
	private int rightX, rightY, rightW, rightH;
	private int treeY, treeH;

	public NbtStudioScreen(Screen parent, String titleText, CompoundTag initial, Consumer<CompoundTag> onSave) {
		super(Component.literal(titleText));
		this.parent = parent;
		this.titleText = titleText;
		this.onSave = onSave;
		this.rootTag = initial != null ? initial.copy() : new CompoundTag();
		this.expandedPaths.add("root");
	}

	private void showStatus(String msg) {
		this.statusMsg = msg;
		this.statusUntilMs = System.currentTimeMillis() + 3000L;
	}

	// ---------------------------------------------------------------- tree model

	private static String childPath(String parentPath, String key) {
		return parentPath + (SIMPLE_KEY.matcher(key).matches() ? "." + key : ".\"" + key.replace("\"", "\\\"") + "\"");
	}

	private void rebuildTree() {
		visibleNodes.clear();
		String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		collectNodes("root", null, "root", rootTag, null, -1, 0, q);
	}

	/** Adds the node (and its visible children); with a search query only matches and their ancestors are kept. */
	private boolean collectNodes(String path, String parentPath, String key, Tag tag, Tag parentTag, int listIdx, int depth, String q) {
		boolean expandable = tag instanceof CompoundTag || tag instanceof ListTag;
		boolean expanded = !q.isEmpty() || expandedPaths.contains(path);
		boolean matches = q.isEmpty() || key.toLowerCase(Locale.ROOT).contains(q)
			|| (!expandable && preview(tag).toLowerCase(Locale.ROOT).contains(q));
		int insertAt = visibleNodes.size();
		visibleNodes.add(new TreeNode(path, parentPath, key, tag, parentTag, listIdx, depth, expandable, expanded));
		boolean childMatched = false;
		if (expandable && expanded) {
			if (tag instanceof CompoundTag comp) {
				List<String> keys = new ArrayList<>(comp.keySet());
				Collections.sort(keys);
				for (String k : keys) {
					Tag child = comp.get(k);
					if (child != null) {
						childMatched |= collectNodes(childPath(path, k), path, k, child, comp, -1, depth + 1, q);
					}
				}
			} else if (tag instanceof ListTag list) {
				for (int i = 0; i < list.size(); i++) {
					childMatched |= collectNodes(path + "[" + i + "]", path, "[" + i + "]", list.get(i), list, i, depth + 1, q);
				}
			}
		}
		if (!matches && !childMatched && parentPath != null) {
			visibleNodes.remove(insertAt);
			return false;
		}
		return true;
	}

	private TreeNode findSelectedNode() {
		for (TreeNode n : visibleNodes) {
			if (n.path().equals(selectedPath)) return n;
		}
		if (!visibleNodes.isEmpty()) {
			selectedPath = visibleNodes.getFirst().path();
			return visibleNodes.getFirst();
		}
		return null;
	}

	private void select(String path) {
		if (!path.equals(selectedPath)) {
			selectedPath = path;
			snbtMode = false;
			draftSnbt = null;
			draftNewKey = "";
			draftNewVal = "";
			draftNewKind = null;
			keyError = valueError = addError = snbtError = null;
		}
	}

	// ---------------------------------------------------------------- layout

	@Override
	protected void init() {
		this.clearWidgets();
		rebuildTree();

		int marginX = Math.max(8, Math.min(30, this.width / 16));
		int marginY = Math.max(8, Math.min(20, this.height / 18));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int contentY = panelY + 34;
		int contentH = panelH - 42;
		leftW = Math.max(150, Math.min(280, (int) (panelW * 0.36)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;
		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		this.addRenderableWidget(new StyledButton(panelX + panelW - 70, panelY + 8, 62, 18, Component.literal("Cancel"), this::onClose)
			.withTooltipText("Discard all changes made in this studio"));
		this.addRenderableWidget(new StyledButton(panelX + panelW - 70 - 98, panelY + 8, 92, 18, Component.literal("Save & Close"), () -> {
			if (onSave != null) onSave.accept(rootTag.copy());
			this.onClose();
		}, COL_ACCENT_GREEN).withTooltipText("Write the NBT back to the item"));

		EditBox searchBox = new EditBox(this.font, leftX + 6, leftY + 6, leftW - 12, 17, Component.literal("Search"));
		searchBox.setHint(Component.literal("Filter keys / values…"));
		searchBox.setTooltip(Tooltip.create(Component.literal("Show only entries whose key or value contains this text (their parents stay visible)")));
		searchBox.setValue(searchQuery);
		searchBox.setResponder(q -> {
			searchQuery = q;
			treeScroll = 0;
			rebuildTree();
		});
		this.addRenderableWidget(searchBox);

		treeY = leftY + 27;
		treeH = Math.max(40, leftH - 33);

		TreeNode sel = findSelectedNode();
		rightPane = null;
		if (sel != null) {
			String scrollKey = sel.path() + (snbtMode ? "#snbt" : "");
			if (!scrollKey.equals(rightScrollFor)) {
				rightScroll = 0;
				rightScrollFor = scrollKey;
			}
			// the node editor keeps its bottom utility row fixed below the scrolling area
			rightPane = new ScrollPane(rightX, rightY, rightW, snbtMode ? rightH : rightH - 28);
			rightAdd = rightPane.adder(this::addRenderableWidget);
			int bottom = snbtMode ? buildSnbtEditor(sel) : buildNodeEditor(sel);
			int clamped = rightPane.finish(bottom, rightScroll, v -> { rightScroll = v; this.init(); });
			if (clamped != rightScroll) {
				rightScroll = clamped;
				this.init();
			}
		}
	}

	private int rightScroll = 0;
	private String rightScrollFor = null;
	private ScrollPane rightPane;
	private java.util.function.Consumer<net.minecraft.client.gui.components.AbstractWidget> rightAdd = this::addRenderableWidget;

	private void errorLine(FormBuilder form, Supplier<String> error) {
		rightAdd.accept(new TextLabel(form.x(), form.y() - 3, form.width(), 10,
			() -> error.get() == null ? null : Component.literal("✗ " + de.cubenation.itemstudio.ComponentCodecHelper.shortError(error.get())), FormBuilder.COL_ERROR));
		form.gap(9);
	}

	/** @return the y where the scrolling content ended */
	private int buildNodeEditor(TreeNode sel) {
		int x = rightX + 6;
		int w = rightW - 12;
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 6 - rightScroll, w, Math.min(84, w * 2 / 5));
		Kind kind = Kind.of(sel.tag());
		form.heading(sel.path());
		form.note("Type: " + (kind == null ? sel.tag().getType().getPrettyName() : kind.label + " — " + kind.description));

		// Rename (only children of a compound have a key)
		if (sel.parentTag() instanceof CompoundTag parentComp) {
			EditBox keyBox = form.text("Key", "Name of this entry inside its parent compound. Type a new name and press Rename.",
				sel.key(), "key name", 256, t -> keyError = null);
			keyBox.setWidth(Math.max(40, keyBox.getWidth() - 62));
			StyledButton rename = new StyledButton(keyBox.getX() + keyBox.getWidth() + 4, keyBox.getY(), 58, 18, Component.literal("Rename"), () -> {
				String nk = keyBox.getValue();
				if (nk.isEmpty()) {
					keyError = "key must not be empty";
				} else if (nk.equals(sel.key())) {
					keyError = null;
				} else if (parentComp.contains(nk)) {
					keyError = "\"" + nk + "\" already exists here";
				} else {
					Tag t = parentComp.remove(sel.key());
					parentComp.put(nk, t);
					String newPath = childPath(sel.parentPath(), nk);
					if (expandedPaths.remove(sel.path())) expandedPaths.add(newPath);
					selectedPath = newPath;
					keyError = null;
					showStatus("Renamed to " + nk);
					this.init();
				}
			}, COL_ACCENT_BLUE).withTooltipText("Apply the new key name");
			rightAdd.accept(rename);
			errorLine(form, () -> keyError);
		} else if (sel.parentTag() instanceof ListTag) {
			form.note("List element #" + sel.listIdx() + " (list elements have no key).");
		}

		if (kind == null) {
			form.note("This tag type can only be edited as SNBT.");
		} else if (kind == Kind.COMPOUND || kind == Kind.LIST) {
			buildAddChild(form, sel, kind);
		} else {
			buildValueEditor(form, sel, kind);
		}
		int contentBottom = form.y();

		// Bottom utility row (fixed, not part of the scrolling area)
		int botY = rightY + rightH - 24;
		int bw = (w - 6) / 3;
		this.addRenderableWidget(new StyledButton(x, botY, bw, 18, Component.literal("Edit SNBT…"), () -> {
			snbtMode = true;
			draftSnbt = null;
			snbtError = null;
			this.init();
		}).withTooltipText("Edit this entry (and everything inside it) as SNBT text"));
		this.addRenderableWidget(new StyledButton(x + bw + 3, botY, bw, 18, Component.literal("Copy SNBT"), () -> {
			if (this.minecraft != null) {
				this.minecraft.keyboardHandler.setClipboard(sel.tag().toString());
				showStatus("Copied SNBT to clipboard");
			}
		}).withTooltipText("Copy this entry as SNBT to the clipboard"));
		StyledButton remove = new StyledButton(x + (bw + 3) * 2, botY, w - (bw + 3) * 2, 18, Component.literal("× Remove"), () -> {
			if (sel.parentTag() instanceof CompoundTag comp) {
				comp.remove(sel.key());
			} else if (sel.parentTag() instanceof ListTag list && sel.listIdx() >= 0 && sel.listIdx() < list.size()) {
				list.remove(sel.listIdx());
			}
			select(sel.parentPath() == null ? "root" : sel.parentPath());
			showStatus("Removed " + sel.key());
			this.init();
		}, COL_ACCENT_RED).withTooltipText(sel.parentTag() == null ? "The root compound cannot be removed"
			: "Remove \"" + sel.key() + "\"" + (kind != null && kind.container() ? " and everything inside it" : ""));
		remove.active = sel.parentTag() != null;
		this.addRenderableWidget(remove);
		return contentBottom;
	}

	private void buildValueEditor(FormBuilder form, TreeNode sel, Kind kind) {
		String hint = switch (kind) {
			case STRING -> "text";
			case FLOAT, DOUBLE -> "e.g. 1.5";
			case BYTE -> "-128 … 127, true / false";
			case BYTE_ARRAY, INT_ARRAY, LONG_ARRAY -> "comma-separated, e.g. 1, 2, 3";
			default -> "whole number";
		};
		String tip = kind.description + (kind.array() ? " Separate values with commas." : "") + " Changes apply as you type; invalid input is shown in red and not applied.";
		EditBox box = form.text(kind.array() ? "Values" : "Value", tip, editString(sel.tag()), hint, 32767, t -> {});
		box.setResponder(t -> {
			try {
				Tag parsed = parse(kind, t);
				replaceInParent(sel, parsed);
				valueError = null;
				box.setTextColor(0xFFE0E0E0);
				rebuildTree();
			} catch (IllegalArgumentException e) {
				valueError = e.getMessage();
				box.setTextColor(FormBuilder.COL_ERROR);
			}
		});
		errorLine(form, () -> valueError);
		if (kind == Kind.BYTE) {
			byte b = ((ByteTag) sel.tag()).byteValue();
			if (b == 0 || b == 1) {
				form.toggle("As boolean", "Bytes 1 / 0 are how NBT stores true / false.", b == 1, v -> {
					replaceInParent(sel, ByteTag.valueOf(v));
					valueError = null;
					this.init();
				});
			}
		}
		if (kind.array()) {
			int n = ((net.minecraft.nbt.CollectionTag) sel.tag()).size();
			form.note(n + " element(s). Arrays can only hold " + kind.label.replace(" array", "").toLowerCase(Locale.ROOT) + "s.");
		}
	}

	private void buildAddChild(FormBuilder form, TreeNode sel, Kind kind) {
		boolean isList = kind == Kind.LIST;
		if (isList) {
			ListTag list = (ListTag) sel.tag();
			Kind elem = listElementKind(list);
			String info;
			if (list.isEmpty()) {
				info = "Empty list — the first element decides the element type.";
			} else if (elem != null) {
				info = list.size() + " element(s), all of type " + elem.label + ".";
			} else {
				info = list.size() + " element(s) of mixed types. Minecraft stores mixed lists by wrapping elements; most readers expect one type.";
			}
			form.note(info);
			if (draftNewKind == null) {
				draftNewKind = elem != null ? elem : Kind.STRING;
			}
		} else {
			form.note(((CompoundTag) sel.tag()).size() + " entr" + (((CompoundTag) sel.tag()).size() == 1 ? "y" : "ies") + ".");
			if (draftNewKind == null) draftNewKind = Kind.STRING;
		}
		form.heading(isList ? "Add element" : "Add child");

		if (!isList) {
			form.text("New key", "Key of the new entry. Must not already exist in this compound.", draftNewKey, "my_key", 256, t -> {
				draftNewKey = t;
				addError = null;
			});
		}
		List<RegistrySearchList.Entry> kinds = new ArrayList<>();
		for (Kind k : Kind.values()) {
			kinds.add(RegistrySearchList.Entry.ofColor(k.id, k.label + " — " + k.description, k.color & 0xFFFFFF));
		}
		Kind listElem = isList ? listElementKind((ListTag) sel.tag()) : null;
		form.dropdown("Type", "NBT type of the new " + (isList ? "element" : "entry") + ".", kinds, draftNewKind.id, draftNewKind.label, false, e -> {
			Kind k = Kind.byId(e.id());
			if (k != null) {
				draftNewKind = k;
				addError = null;
			}
		});
		if (isList && listElem != null && draftNewKind != listElem) {
			rightAdd.accept(new TextLabel(form.x(), form.y() - 3, form.width(), 10,
				Component.literal("⚠ Differs from the list's element type (" + listElem.label + ")"), COL_WARN));
			form.gap(9);
		}
		if (!draftNewKind.container()) {
			Kind k = draftNewKind;
			EditBox val = form.text(k.array() ? "Values" : "Value", k.description + (k.array() ? " Separate values with commas." : "")
				+ " Empty = 0 / empty text.", draftNewVal, k.array() ? "1, 2, 3" : k == Kind.STRING ? "text" : "0", 32767, t -> {});
			val.setResponder(t -> {
				draftNewVal = t;
				try {
					parse(k, t);
					addError = null;
					val.setTextColor(0xFFE0E0E0);
				} catch (IllegalArgumentException ex) {
					addError = ex.getMessage();
					val.setTextColor(FormBuilder.COL_ERROR);
				}
			});
		}
		errorLine(form, () -> addError);
		form.button(isList ? "+ Add element" : "+ Add child", isList ? "Append the new element to the end of this list" : "Add the new entry to this compound",
			COL_ACCENT_GREEN, () -> addChildTo(sel));
	}

	/** @return the y where the content ended */
	private int buildSnbtEditor(TreeNode sel) {
		int x = rightX + 6;
		int w = rightW - 12;
		FormBuilder form = new FormBuilder(this.font, rightAdd, x, rightY + 6 - rightScroll, w);
		form.heading("SNBT: " + sel.path());
		form.note(sel.parentTag() == null
			? "Edit the whole root as SNBT. It must be a compound { … }."
			: "Edit this entry as SNBT, e.g. 5b, 1.5f, \"text\", [I; 1, 2], {key: 1}. The type may change.");
		if (draftSnbt == null) draftSnbt = sel.tag().toString();
		EditBox box = new EditBox(this.font, x, form.y(), w, 18, Component.literal("SNBT"));
		box.setMaxLength(Integer.MAX_VALUE);
		box.setValue(draftSnbt);
		box.setTooltip(Tooltip.create(Component.literal("SNBT text of the selected entry. Press Apply to replace it.")));
		box.setResponder(t -> {
			draftSnbt = t;
			snbtError = null;
		});
		rightAdd.accept(box);
		form.gap(24);
		errorLine(form, () -> snbtError);
		int bw = (w - 4) / 2;
		rightAdd.accept(new StyledButton(x, form.y(), bw, 18, Component.literal("Apply SNBT"), () -> {
			Tag parsed;
			try {
				parsed = TagParser.create(NbtOps.INSTANCE).parseFully(draftSnbt);
			} catch (CommandSyntaxException e) {
				snbtError = de.cubenation.itemstudio.editor.SnbtProblem.of(draftSnbt, e.getMessage()).summary();
				return;
			}
			if (sel.parentTag() == null) {
				if (!(parsed instanceof CompoundTag c)) {
					snbtError = "the root must be a compound { … }";
					return;
				}
				for (String k : new ArrayList<>(rootTag.keySet())) rootTag.remove(k);
				for (String k : c.keySet()) rootTag.put(k, c.get(k));
			} else {
				replaceInParent(sel, parsed);
			}
			snbtMode = false;
			draftSnbt = null;
			snbtError = null;
			showStatus("Applied SNBT");
			this.init();
		}, COL_ACCENT_GREEN).withTooltipText("Parse the text and replace the entry"));
		rightAdd.accept(new StyledButton(x + bw + 4, form.y(), w - bw - 4, 18, Component.literal("Back"), () -> {
			snbtMode = false;
			draftSnbt = null;
			snbtError = null;
			this.init();
		}).withTooltipText("Return to the field editor without applying"));
		return form.y() + 22;
	}

	// ---------------------------------------------------------------- mutations

	private void addChildTo(TreeNode sel) {
		Kind k = draftNewKind == null ? Kind.STRING : draftNewKind;
		Tag newTag;
		try {
			newTag = parse(k, draftNewVal);
		} catch (IllegalArgumentException e) {
			addError = e.getMessage();
			return;
		}
		if (sel.tag() instanceof CompoundTag comp) {
			if (draftNewKey.isEmpty()) {
				addError = "enter a key first";
				return;
			}
			if (comp.contains(draftNewKey)) {
				addError = "\"" + draftNewKey + "\" already exists here";
				return;
			}
			comp.put(draftNewKey, newTag);
			expandedPaths.add(sel.path());
			showStatus("Added " + draftNewKey);
			select(childPath(sel.path(), draftNewKey));
		} else if (sel.tag() instanceof ListTag list) {
			list.add(newTag);
			expandedPaths.add(sel.path());
			showStatus("Added element [" + (list.size() - 1) + "]");
			select(sel.path() + "[" + (list.size() - 1) + "]");
		}
		this.init();
	}

	private void replaceInParent(TreeNode sel, Tag replacement) {
		if (sel.parentTag() instanceof CompoundTag comp) {
			comp.put(sel.key(), replacement);
		} else if (sel.parentTag() instanceof ListTag list && sel.listIdx() >= 0 && sel.listIdx() < list.size()) {
			list.set(sel.listIdx(), replacement);
		}
	}

	private static Kind listElementKind(ListTag list) {
		Kind k = null;
		for (Tag t : list) {
			Kind tk = Kind.of(t);
			if (k == null) k = tk;
			else if (k != tk) return null;
		}
		return k;
	}

	// ---------------------------------------------------------------- parsing & formatting

	/** Parses user input for the given type; throws IllegalArgumentException with a short reason. */
	private static Tag parse(Kind k, String raw) {
		String t = raw == null ? "" : raw.trim();
		return switch (k) {
			case COMPOUND -> new CompoundTag();
			case LIST -> new ListTag();
			case STRING -> StringTag.valueOf(raw == null ? "" : raw);
			case BYTE -> {
				String s = t.toLowerCase(Locale.ROOT);
				if (s.equals("true")) yield ByteTag.valueOf(true);
				if (s.equals("false")) yield ByteTag.valueOf(false);
				yield ByteTag.valueOf((byte) whole(t, 'b', Byte.MIN_VALUE, Byte.MAX_VALUE));
			}
			case SHORT -> ShortTag.valueOf((short) whole(t, 's', Short.MIN_VALUE, Short.MAX_VALUE));
			case INT -> IntTag.valueOf((int) whole(t, 'i', Integer.MIN_VALUE, Integer.MAX_VALUE));
			case LONG -> LongTag.valueOf(whole(t, 'l', Long.MIN_VALUE, Long.MAX_VALUE));
			case FLOAT -> FloatTag.valueOf((float) decimal(t, 'f', true));
			case DOUBLE -> DoubleTag.valueOf(decimal(t, 'd', false));
			case BYTE_ARRAY -> {
				List<String> parts = split(t);
				byte[] out = new byte[parts.size()];
				for (int i = 0; i < out.length; i++) out[i] = (byte) element(parts, i, 'b', Byte.MIN_VALUE, Byte.MAX_VALUE);
				yield new ByteArrayTag(out);
			}
			case INT_ARRAY -> {
				List<String> parts = split(t);
				int[] out = new int[parts.size()];
				for (int i = 0; i < out.length; i++) out[i] = (int) element(parts, i, 'i', Integer.MIN_VALUE, Integer.MAX_VALUE);
				yield new IntArrayTag(out);
			}
			case LONG_ARRAY -> {
				List<String> parts = split(t);
				long[] out = new long[parts.size()];
				for (int i = 0; i < out.length; i++) out[i] = element(parts, i, 'l', Long.MIN_VALUE, Long.MAX_VALUE);
				yield new LongArrayTag(out);
			}
		};
	}

	private static List<String> split(String t) {
		List<String> out = new ArrayList<>();
		if (t.isBlank()) return out;
		for (String p : t.split(",")) out.add(p.trim());
		return out;
	}

	private static long element(List<String> parts, int i, char suffix, long min, long max) {
		try {
			return whole(parts.get(i), suffix, min, max);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("value " + (i + 1) + ": " + e.getMessage());
		}
	}

	private static String stripSuffix(String t, char suffix) {
		if (t.length() > 1 && Character.toLowerCase(t.charAt(t.length() - 1)) == suffix) {
			return t.substring(0, t.length() - 1);
		}
		return t;
	}

	private static long whole(String raw, char suffix, long min, long max) {
		String t = stripSuffix(raw.trim(), suffix);
		if (t.isEmpty()) return 0;
		if (!t.matches("[-+]?\\d+")) throw new IllegalArgumentException("not a whole number");
		long v;
		try {
			v = Long.parseLong(t);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("out of range " + min + " … " + max);
		}
		if (v < min || v > max) throw new IllegalArgumentException("out of range " + min + " … " + max);
		return v;
	}

	private static double decimal(String raw, char suffix, boolean isFloat) {
		String t = stripSuffix(raw.trim(), suffix).replace(',', '.');
		if (t.isEmpty()) return 0;
		double v;
		try {
			v = Double.parseDouble(t);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("not a number");
		}
		if (!Double.isFinite(v) || (isFloat && !Float.isFinite((float) v))) {
			throw new IllegalArgumentException("number too large");
		}
		return v;
	}

	/** Text shown in the value box for editing. */
	private static String editString(Tag tag) {
		if (tag instanceof StringTag s) return s.value();
		if (tag instanceof NumericTag n) return n.box().toString();
		if (tag instanceof ByteArrayTag a) {
			StringBuilder sb = new StringBuilder();
			for (byte b : a.getAsByteArray()) sb.append(sb.isEmpty() ? "" : ", ").append(b);
			return sb.toString();
		}
		if (tag instanceof IntArrayTag a) {
			StringBuilder sb = new StringBuilder();
			for (int v : a.getAsIntArray()) sb.append(sb.isEmpty() ? "" : ", ").append(v);
			return sb.toString();
		}
		if (tag instanceof LongArrayTag a) {
			StringBuilder sb = new StringBuilder();
			for (long v : a.getAsLongArray()) sb.append(sb.isEmpty() ? "" : ", ").append(v);
			return sb.toString();
		}
		return tag.toString();
	}

	private static String preview(Tag tag) {
		if (tag instanceof CompoundTag c) return "{" + c.size() + (c.size() == 1 ? " entry}" : " entries}");
		if (tag instanceof ListTag l) return "[" + l.size() + (l.size() == 1 ? " element]" : " elements]");
		if (tag instanceof StringTag s) return "\"" + s.value() + "\"";
		if (tag instanceof NumericTag n) return n.box().toString();
		return tag.toString();
	}

	// ---------------------------------------------------------------- rendering & input

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);
		graphics.text(this.font, titleText + "  ·  NBT Studio", panelX + 10, panelY + 13, COL_TEXT_PRIMARY);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);
		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE, COL_BORDER);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE, COL_BORDER);
		renderTree(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (rightPane != null) {
			rightPane.renderScrollbar(graphics, rightScroll);
		}

		if (statusMsg != null && System.currentTimeMillis() < statusUntilMs) {
			int tw = Math.min(panelW - 40, this.font.width(statusMsg) + 18);
			int tx = panelX + (panelW - tw) / 2;
			int ty = panelY + 8;
			drawPanel(graphics, tx, ty, tw, 18, 0xEE14532D, COL_ACCENT_GREEN);
			graphics.centeredText(this.font, statusMsg, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	private void renderTree(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int lx = leftX + 4;
		int lw = leftW - 8;
		int maxScroll = Math.max(0, visibleNodes.size() * ROW_H - treeH);
		treeScroll = Math.max(0, Math.min(treeScroll, maxScroll));
		if (visibleNodes.size() <= 1 && !searchQuery.isBlank()) {
			graphics.text(this.font, "No matches.", lx + 6, treeY + ROW_H + 4, COL_TEXT_MUTED);
		}
		graphics.enableScissor(lx, treeY, lx + lw, treeY + treeH);
		for (int i = 0; i < visibleNodes.size(); i++) {
			int ry = treeY + i * ROW_H - (int) treeScroll;
			if (ry + ROW_H < treeY || ry > treeY + treeH) continue;
			TreeNode n = visibleNodes.get(i);
			boolean sel = n.path().equals(selectedPath);
			boolean hov = mouseX >= lx && mouseX < lx + lw && mouseY >= Math.max(treeY, ry) && mouseY < Math.min(treeY + treeH, ry + ROW_H);
			if (sel) {
				graphics.fill(lx, ry, lx + lw, ry + ROW_H - 1, 0x662563EB);
			} else if (hov) {
				graphics.fill(lx, ry, lx + lw, ry + ROW_H - 1, 0x443B82F6);
			}
			int indent = lx + 3 + n.depth() * 9;
			if (n.expandable()) {
				graphics.text(this.font, n.expanded() ? "▾" : "▸", indent, ry + 4, COL_TEXT_PRIMARY);
			}
			Kind k = Kind.of(n.tag());
			String badge = k == null ? "?" : k.badge;
			int bx = indent + 9;
			graphics.text(this.font, badge, bx, ry + 4, k == null ? COL_TEXT_MUTED : k.color);
			int kx = bx + Math.max(this.font.width(badge), this.font.width("short")) + 4;
			String label = n.key() + ": " + preview(n.tag());
			graphics.text(this.font, this.font.plainSubstrByWidth(label, Math.max(20, (lx + lw - 4) - kx)), kx, ry + 4, COL_TEXT_PRIMARY);
		}
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int lx = leftX + 4;
			int lw = leftW - 8;
			if (event.x() >= lx && event.x() < lx + lw && event.y() >= treeY && event.y() < treeY + treeH) {
				int idx = (int) ((event.y() - treeY + treeScroll) / ROW_H);
				if (idx >= 0 && idx < visibleNodes.size()) {
					TreeNode n = visibleNodes.get(idx);
					int toggleX = lx + 3 + n.depth() * 9;
					if (n.expandable() && (doubleClick || (event.x() >= toggleX - 2 && event.x() <= toggleX + 9))) {
						if (!expandedPaths.remove(n.path())) {
							expandedPaths.add(n.path());
						}
					}
					select(n.path());
					this.init();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= leftX && mouseX <= leftX + leftW && mouseY >= treeY && mouseY <= treeY + treeH) {
			int maxScroll = Math.max(0, visibleNodes.size() * ROW_H - treeH);
			if (maxScroll > 0) {
				treeScroll = Math.max(0, Math.min(maxScroll, treeScroll - scrollY * ROW_H * 2));
				return true;
			}
		}
		if (rightPane != null && rightPane.contains(mouseX, mouseY) && rightPane.maxScroll() > 0) {
			int next = rightPane.scrollBy(rightScroll, scrollY);
			if (next != rightScroll) {
				rightScroll = next;
				this.init();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg, int border) {
		g.fill(x, y, x + w, y + h, bg);
		g.fill(x, y, x + w, y + 1, border);
		g.fill(x, y + h - 1, x + w, y + h, border);
		g.fill(x, y, x + 1, y + h, border);
		g.fill(x + w - 1, y, x + w, y + h, border);
	}
}
