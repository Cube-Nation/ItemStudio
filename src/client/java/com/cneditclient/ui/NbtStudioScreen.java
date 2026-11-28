package com.cneditclient.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;

import java.util.*;
import java.util.function.Consumer;

/**
 * Full-screen generic NBT Tree Studio (NBTExplorer-style) for CustomData / CompoundTag components.
 * Supports arbitrarily nested CompoundTag & ListTag trees, searching, editing values, adding children, and copying SNBT.
 */
public class NbtStudioScreen extends Screen {
	private record TreeNode(
		String path,
		String key,
		Tag tag,
		Tag parentTag,
		int listIdx,
		int depth,
		boolean expandable,
		boolean expanded
	) {}

	private static final int COL_BG_OUTER = 0xEE0F172A;
	private static final int COL_BG_PANE = 0xDD111827;
	private static final int COL_BORDER = 0xFF334155;
	private static final int COL_TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int COL_TEXT_MUTED = 0xFF94A3B8;
	private static final int COL_ACCENT_BLUE = 0xFF3B82F6;
	private static final int COL_ACCENT_GREEN = 0xFF22C55E;
	private static final int COL_ACCENT_RED = 0xFFEF4444;
	private static final int ROW_H = 18;

	private static final String[] ADD_TYPES = {"String", "Int", "Double", "Byte", "{}", "[]"};

	private final Screen parent;
	private final String titleText;
	private final Consumer<CompoundTag> onSave;
	private final CompoundTag rootTag;

	private final Set<String> expandedPaths = new HashSet<>();
	private final List<TreeNode> visibleNodes = new ArrayList<>();
	private String selectedPath = "root";
	private String searchQuery = "";
	private double treeScroll = 0;

	// Drafts for right-pane editor
	private String draftValue = "";
	private String draftNewKey = "my_key";
	private String draftNewVal = "";
	private int draftNewTypeIdx = 0; // 0=String, 1=Int, 2=Double, 3=Byte, 4=Compound, 5=List
	private String statusMsg = null;
	private long statusUntilMs = 0;

	// Layout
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

	private void rebuildTree() {
		visibleNodes.clear();
		String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		collectNodes("root", "root", rootTag, null, -1, 0, q);
	}

	private void collectNodes(String path, String key, Tag tag, Tag parentTag, int listIdx, int depth, String q) {
		boolean expandable = tag instanceof CompoundTag || tag instanceof ListTag;
		boolean expanded = !q.isEmpty() || expandedPaths.contains(path);

		boolean matches = q.isEmpty()
			|| key.toLowerCase(Locale.ROOT).contains(q)
			|| tagPreview(tag).toLowerCase(Locale.ROOT).contains(q);

		if (matches || path.equals("root")) {
			visibleNodes.add(new TreeNode(path, key, tag, parentTag, listIdx, depth, expandable, expanded));
		}

		if (expandable && expanded) {
			if (tag instanceof CompoundTag comp) {
				List<String> keys = new ArrayList<>(comp.keySet());
				Collections.sort(keys);
				for (String k : keys) {
					Tag child = comp.get(k);
					if (child != null) {
						collectNodes(path + "." + k, k, child, comp, -1, depth + 1, q);
					}
				}
			} else if (tag instanceof ListTag list) {
				for (int i = 0; i < list.size(); i++) {
					Tag child = list.get(i);
					collectNodes(path + "[" + i + "]", "[" + i + "]", child, list, i, depth + 1, q);
				}
			}
		}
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

	@Override
	protected void init() {
		this.clearWidgets();
		rebuildTree();

		int marginX = Math.max(12, Math.min(36, this.width / 14));
		int marginY = Math.max(10, Math.min(24, this.height / 16));
		panelX = marginX;
		panelY = marginY;
		panelW = this.width - marginX * 2;
		panelH = this.height - marginY * 2;

		int headerH = 30;
		int contentY = panelY + headerH + 4;
		int contentH = panelH - headerH - 12;

		leftW = Math.max(175, Math.min(280, (int) (panelW * 0.45)));
		leftX = panelX + 8;
		leftY = contentY;
		leftH = contentH;

		rightX = leftX + leftW + 8;
		rightY = contentY;
		rightW = panelX + panelW - rightX - 8;
		rightH = contentH;

		// Header buttons
		int cancelW = 62;
		int saveW = 92;
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - 8, panelY + 6, cancelW, 18, Component.literal("Cancel"), this::onClose)
		);
		this.addRenderableWidget(
			new StyledButton(panelX + panelW - cancelW - saveW - 14, panelY + 6, saveW, 18, Component.literal("Save & Close"), () -> {
				if (onSave != null) onSave.accept(rootTag.copy());
				this.onClose();
			}, COL_ACCENT_GREEN)
		);

		// Left Pane: Search Box + Tree area
		EditBox searchBox = new EditBox(this.font, leftX + 6, leftY + 6, leftW - 12, 17, Component.literal("Search"));
		searchBox.setHint(Component.literal("Filter keys / values…"));
		searchBox.setValue(searchQuery);
		searchBox.setResponder(q -> {
			searchQuery = q;
			treeScroll = 0;
			rebuildTree();
		});
		this.addRenderableWidget(searchBox);

		treeY = leftY + 27;
		treeH = Math.max(40, leftH - 33);

		// Right Pane: Selected Node Editor
		TreeNode sel = findSelectedNode();
		if (sel != null) {
			buildNodeEditor(sel);
		}
	}

	private void buildNodeEditor(TreeNode sel) {
		int rx = rightX + 8;
		int rw = rightW - 16;
		int cy = rightY + 28;

		if (sel.tag() instanceof CompoundTag || sel.tag() instanceof ListTag) {
			boolean isCompound = sel.tag() instanceof CompoundTag;

			if (isCompound) {
				EditBox keyBox = new EditBox(this.font, rx, cy + 12, rw, 17, Component.literal("Key"));
				keyBox.setHint(Component.literal("New key name"));
				keyBox.setValue(draftNewKey);
				keyBox.setResponder(v -> draftNewKey = v.trim());
				this.addRenderableWidget(keyBox);
				cy += 34;
			}

			// Type selector row (6 buttons)
			int btnW = Math.max(26, (rw - 15) / ADD_TYPES.length);
			for (int i = 0; i < ADD_TYPES.length; i++) {
				final int idx = i;
				int bx = rx + i * (btnW + 3);
				this.addRenderableWidget(
					new StyledButton(bx, cy + 12, btnW, 17, Component.literal(ADD_TYPES[i]), () -> {
						draftNewTypeIdx = idx;
						this.init();
					}, draftNewTypeIdx == i ? COL_ACCENT_BLUE : 0).setHighlighted(draftNewTypeIdx == i)
				);
			}
			cy += 34;

			// Value box (for primitive types)
			if (draftNewTypeIdx < 4) {
				EditBox valBox = new EditBox(this.font, rx, cy + 12, rw, 17, Component.literal("Value"));
				valBox.setHint(Component.literal(switch (draftNewTypeIdx) {
					case 0 -> "Text value";
					case 1 -> "Integer (e.g. 42)";
					case 2 -> "Double (e.g. 1.5)";
					default -> "Byte / Bool (0 or 1)";
				}));
				valBox.setValue(draftNewVal);
				valBox.setResponder(v -> draftNewVal = v);
				this.addRenderableWidget(valBox);
				cy += 34;
			}

			this.addRenderableWidget(
				new StyledButton(rx, cy + 4, Math.min(130, rw), 19, Component.literal("+ Add Child"), () -> addChildTo(sel), COL_ACCENT_GREEN)
			);
		} else {
			// Primitive value editor
			draftValue = primitiveToString(sel.tag());
			EditBox valBox = new EditBox(this.font, rx, cy + 12, rw, 18, Component.literal("Value"));
			valBox.setMaxLength(1024);
			valBox.setValue(draftValue);
			valBox.setResponder(v -> draftValue = v);
			this.addRenderableWidget(valBox);
			cy += 36;

			this.addRenderableWidget(
				new StyledButton(rx, cy, 100, 19, Component.literal("Update Value"), () -> updatePrimitiveValue(sel), COL_ACCENT_BLUE)
			);

			if (sel.tag() instanceof ByteTag) {
				this.addRenderableWidget(
					new StyledButton(rx + 106, cy, 56, 19, Component.literal("Toggle 0/1"), () -> {
						byte next = ((ByteTag) sel.tag()).byteValue() == 0 ? (byte) 1 : (byte) 0;
						replaceInParent(sel, ByteTag.valueOf(next));
						showStatus("Set to " + next + "b");
						this.init();
					})
				);
			}
		}

		// Bottom utility row: Copy SNBT + Delete
		int botY = rightY + rightH - 26;
		this.addRenderableWidget(
			new StyledButton(rx, botY, 76, 18, Component.literal("Copy SNBT"), () -> {
				if (this.minecraft != null) {
					this.minecraft.keyboardHandler.setClipboard(sel.tag().toString());
					showStatus("Copied SNBT!");
				}
			})
		);

		if (sel.parentTag() != null) {
			this.addRenderableWidget(
				new StyledButton(rx + rw - 64, botY, 64, 18, Component.literal("Delete"), () -> {
					if (sel.parentTag() instanceof CompoundTag comp) {
						comp.remove(sel.key());
					} else if (sel.parentTag() instanceof ListTag list && sel.listIdx() >= 0 && sel.listIdx() < list.size()) {
						list.remove(sel.listIdx());
					}
					selectedPath = "root";
					showStatus("Deleted " + sel.key());
					this.init();
				}, COL_ACCENT_RED)
			);
		}
	}

	private void addChildTo(TreeNode sel) {
		Tag newTag;
		try {
			newTag = switch (draftNewTypeIdx) {
				case 0 -> StringTag.valueOf(draftNewVal);
				case 1 -> IntTag.valueOf(Integer.parseInt(draftNewVal.isEmpty() ? "0" : draftNewVal.trim()));
				case 2 -> DoubleTag.valueOf(Double.parseDouble(draftNewVal.isEmpty() ? "0.0" : draftNewVal.trim()));
				case 3 -> {
					String t = draftNewVal.trim().toLowerCase(Locale.ROOT);
					byte b = ("true".equals(t) || "1".equals(t)) ? (byte) 1 : ("false".equals(t) || "0".equals(t) || t.isEmpty() ? (byte) 0 : Byte.parseByte(t));
					yield ByteTag.valueOf(b);
				}
				case 4 -> new CompoundTag();
				default -> new ListTag();
			};
		} catch (NumberFormatException e) {
			showStatus("Invalid number: " + draftNewVal);
			return;
		}

		if (sel.tag() instanceof CompoundTag comp) {
			if (draftNewKey.isEmpty()) {
				showStatus("Enter a key name first.");
				return;
			}
			comp.put(draftNewKey, newTag);
			expandedPaths.add(sel.path());
			selectedPath = sel.path() + "." + draftNewKey;
			showStatus("Added " + draftNewKey);
		} else if (sel.tag() instanceof ListTag list) {
			list.add(newTag);
			expandedPaths.add(sel.path());
			selectedPath = sel.path() + "[" + (list.size() - 1) + "]";
			showStatus("Added element [" + (list.size() - 1) + "]");
		}
		this.init();
	}

	private void updatePrimitiveValue(TreeNode sel) {
		try {
			Tag old = sel.tag();
			Tag updated;
			if (old instanceof StringTag) {
				updated = StringTag.valueOf(draftValue);
			} else if (old instanceof IntTag) {
				updated = IntTag.valueOf(Integer.parseInt(draftValue.trim()));
			} else if (old instanceof LongTag) {
				updated = LongTag.valueOf(Long.parseLong(draftValue.trim()));
			} else if (old instanceof ShortTag) {
				updated = ShortTag.valueOf(Short.parseShort(draftValue.trim()));
			} else if (old instanceof ByteTag) {
				String t = draftValue.trim().toLowerCase(Locale.ROOT);
				byte b = "true".equals(t) ? (byte) 1 : ("false".equals(t) ? (byte) 0 : Byte.parseByte(t));
				updated = ByteTag.valueOf(b);
			} else if (old instanceof FloatTag) {
				updated = FloatTag.valueOf(Float.parseFloat(draftValue.trim()));
			} else if (old instanceof DoubleTag) {
				updated = DoubleTag.valueOf(Double.parseDouble(draftValue.trim()));
			} else {
				showStatus("Editing this tag type via SNBT only.");
				return;
			}
			replaceInParent(sel, updated);
			showStatus("Updated " + sel.key());
			this.init();
		} catch (NumberFormatException e) {
			showStatus("Invalid value: " + draftValue);
		}
	}

	private void replaceInParent(TreeNode sel, Tag replacement) {
		if (sel.parentTag() instanceof CompoundTag comp) {
			comp.put(sel.key(), replacement);
		} else if (sel.parentTag() instanceof ListTag list && sel.listIdx() >= 0 && sel.listIdx() < list.size()) {
			list.set(sel.listIdx(), replacement);
		}
	}

	private static String primitiveToString(Tag tag) {
		if (tag instanceof StringTag s) return s.value();
		if (tag instanceof NumericTag n) return n.box().toString();
		return tag.toString();
	}

	private static String tagBadge(Tag tag) {
		if (tag instanceof CompoundTag) return "{}";
		if (tag instanceof ListTag) return "[]";
		if (tag instanceof StringTag) return "S";
		if (tag instanceof IntTag) return "I";
		if (tag instanceof LongTag) return "L";
		if (tag instanceof ShortTag) return "Sh";
		if (tag instanceof ByteTag) return "B";
		if (tag instanceof FloatTag) return "F";
		if (tag instanceof DoubleTag) return "D";
		return "?";
	}

	private static int tagBadgeColor(Tag tag) {
		if (tag instanceof CompoundTag) return 0xFFFBBF24;
		if (tag instanceof ListTag) return 0xFF38BDF8;
		if (tag instanceof StringTag) return 0xFF4ADE80;
		if (tag instanceof FloatTag || tag instanceof DoubleTag) return 0xFFC084FC;
		return 0xFF60A5FA;
	}

	private static String tagPreview(Tag tag) {
		if (tag instanceof CompoundTag c) return "{" + c.size() + "}";
		if (tag instanceof ListTag l) return "[" + l.size() + "]";
		if (tag instanceof StringTag s) return "\"" + s.value() + "\"";
		return tag.toString();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x88000000);
		drawPanel(graphics, panelX, panelY, panelW, panelH, COL_BG_OUTER, COL_BORDER);
		graphics.text(this.font, titleText + "  (NBT Tree Studio)", panelX + 10, panelY + 11, COL_TEXT_PRIMARY);
		graphics.fill(panelX + 1, panelY + 29, panelX + panelW - 1, panelY + 30, COL_BORDER);

		drawPanel(graphics, leftX, leftY, leftW, leftH, COL_BG_PANE, COL_BORDER);
		drawPanel(graphics, rightX, rightY, rightW, rightH, COL_BG_PANE, COL_BORDER);

		// Render Tree
		renderTree(graphics, mouseX, mouseY);

		// Render Right-Pane labels
		TreeNode sel = findSelectedNode();
		if (sel != null) {
			graphics.text(this.font, this.font.plainSubstrByWidth(sel.path(), rightW - 16), rightX + 8, rightY + 8, COL_ACCENT_BLUE);
			graphics.text(this.font, "Type: " + sel.tag().getType().getName(), rightX + 8, rightY + 20, COL_TEXT_MUTED);
		}

		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		if (statusMsg != null && System.currentTimeMillis() < statusUntilMs) {
			int tw = Math.min(panelW - 40, this.font.width(statusMsg) + 18);
			int tx = panelX + (panelW - tw) / 2;
			int ty = panelY + panelH - 24;
			drawPanel(graphics, tx, ty, tw, 18, 0xEE14532D, COL_ACCENT_GREEN);
			graphics.centeredText(this.font, statusMsg, tx + tw / 2, ty + 5, COL_TEXT_PRIMARY);
		}
	}

	private void renderTree(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int lx = leftX + 4;
		int lw = leftW - 8;
		int maxScroll = Math.max(0, visibleNodes.size() * ROW_H - treeH);
		treeScroll = Math.max(0, Math.min(treeScroll, maxScroll));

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

			int indent = lx + 4 + n.depth() * 10;
			if (n.expandable()) {
				graphics.text(this.font, n.expanded() ? "▾" : "▸", indent, ry + 4, COL_TEXT_MUTED);
			}
			int bx = indent + 9;
			String badge = tagBadge(n.tag());
			graphics.text(this.font, badge, bx, ry + 4, tagBadgeColor(n.tag()));
			int kx = bx + this.font.width(badge) + 4;
			String label = n.key() + ": " + tagPreview(n.tag());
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
					int toggleX = lx + 4 + n.depth() * 10;
					if (n.expandable() && (doubleClick || (event.x() >= toggleX - 2 && event.x() <= toggleX + 10))) {
						if (expandedPaths.contains(n.path())) {
							expandedPaths.remove(n.path());
						} else {
							expandedPaths.add(n.path());
						}
					}
					selectedPath = n.path();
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
