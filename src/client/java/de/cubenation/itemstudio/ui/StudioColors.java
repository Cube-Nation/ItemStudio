package de.cubenation.itemstudio.ui;

/** The colors all screens share; import them statically. A screen only defines the ones that are its own. */
public final class StudioColors {
	public static final int COL_BG_OUTER = 0xEE0F172A;
	public static final int COL_BG_PANE = 0xDD111827;
	public static final int COL_BORDER = 0xFF334155;

	public static final int COL_TEXT = 0xFFF1F5F9;
	public static final int COL_LABEL = 0xFFCBD5E1;
	public static final int COL_MUTED = 0xFF94A3B8;
	public static final int COL_HEADING = 0xFF60A5FA;

	/** Buttons that save, add or remove. */
	public static final int COL_GREEN = 0xFF22C55E;
	public static final int COL_RED = 0xFFEF4444;
	public static final int COL_BLUE = 0xFF3B82F6;
	public static final int COL_ACCENT = 0xFF38BDF8;

	/** Messages: lighter, so that they read well as text. */
	public static final int COL_OK = 0xFF4ADE80;
	public static final int COL_WARN = 0xFFFBBF24;
	public static final int COL_ERROR = 0xFFF87171;

	private StudioColors() {
	}
}
