package de.cubenation.itemstudio.ui;

/**
 * Color space conversions for the Text Studio color picker and gradients.
 * <ul>
 *   <li>HSV: intuitive picking (saturation/value field + hue bar).</li>
 *   <li>RGB: exact channel values.</li>
 *   <li>OKLCH / OKLab (Björn Ottosson, 2020): perceptually uniform. Equal steps look equally different, so
 *   gradients interpolated in OKLab avoid the muddy gray/dark middle that plain RGB blending produces.</li>
 * </ul>
 * All RGB values are 0xRRGGBB ints.
 */
public final class ColorMath {
	/** Largest chroma that is still useful in the picker (sRGB peaks around 0.32). */
	public static final float OKLCH_MAX_CHROMA = 0.37f;

	private ColorMath() {
	}

	public static int rgb(int r, int g, int b) {
		return (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
	}

	private static int clamp255(int v) {
		return Math.max(0, Math.min(255, v));
	}

	// ------------------------------------------------------------------ HSV

	/** @return {h, s, v} each 0..1 */
	public static float[] rgbToHsv(int rgb) {
		float r = ((rgb >> 16) & 0xFF) / 255f;
		float g = ((rgb >> 8) & 0xFF) / 255f;
		float b = (rgb & 0xFF) / 255f;
		float max = Math.max(r, Math.max(g, b));
		float min = Math.min(r, Math.min(g, b));
		float d = max - min;
		float h = 0f;
		if (d > 0f) {
			if (max == r) {
				h = ((g - b) / d) % 6f;
			} else if (max == g) {
				h = (b - r) / d + 2f;
			} else {
				h = (r - g) / d + 4f;
			}
			h /= 6f;
			if (h < 0f) h += 1f;
		}
		float s = max == 0f ? 0f : d / max;
		return new float[]{h, s, max};
	}

	public static int hsvToRgb(float h, float s, float v) {
		float hh = ((h % 1f) + 1f) % 1f;
		return RichTextDocument.hsvToRgb(Math.min(hh, 0.99999f), clamp01(s), clamp01(v));
	}

	// ------------------------------------------------------------------ OKLab / OKLCH

	private static float toLinear(float c) {
		return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4f);
	}

	private static float toGamma(float c) {
		return c <= 0.0031308f ? 12.92f * c : 1.055f * (float) Math.pow(c, 1f / 2.4f) - 0.055f;
	}

	/** @return {L, a, b} */
	public static float[] rgbToOklab(int rgb) {
		float r = toLinear(((rgb >> 16) & 0xFF) / 255f);
		float g = toLinear(((rgb >> 8) & 0xFF) / 255f);
		float b = toLinear((rgb & 0xFF) / 255f);
		float l = (float) Math.cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b);
		float m = (float) Math.cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b);
		float s = (float) Math.cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b);
		return new float[]{
			0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
			1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
			0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s
		};
	}

	/** Converts OKLab to sRGB; out-of-gamut colors are clipped per channel. */
	public static int oklabToRgb(float L, float a, float b) {
		float l = L + 0.3963377774f * a + 0.2158037573f * b;
		float m = L - 0.1055613458f * a - 0.0638541728f * b;
		float s = L - 0.0894841775f * a - 1.2914855480f * b;
		l = l * l * l;
		m = m * m * m;
		s = s * s * s;
		float r = 4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s;
		float g = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s;
		float bl = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s;
		return rgb(Math.round(clamp01(toGamma(r)) * 255f), Math.round(clamp01(toGamma(g)) * 255f), Math.round(clamp01(toGamma(bl)) * 255f));
	}

	/** True if the OKLab color lies inside sRGB (with a little tolerance). */
	public static boolean oklabInGamut(float L, float a, float b) {
		float l = L + 0.3963377774f * a + 0.2158037573f * b;
		float m = L - 0.1055613458f * a - 0.0638541728f * b;
		float s = L - 0.0894841775f * a - 1.2914855480f * b;
		l = l * l * l;
		m = m * m * m;
		s = s * s * s;
		float r = 4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s;
		float g = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s;
		float bl = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s;
		float e = 0.002f;
		return r >= -e && r <= 1 + e && g >= -e && g <= 1 + e && bl >= -e && bl <= 1 + e;
	}

	/** @return {L 0..1, C 0..~0.37, H 0..360} */
	public static float[] rgbToOklch(int rgb) {
		float[] lab = rgbToOklab(rgb);
		float c = (float) Math.sqrt(lab[1] * lab[1] + lab[2] * lab[2]);
		float h = (float) Math.toDegrees(Math.atan2(lab[2], lab[1]));
		if (h < 0f) h += 360f;
		return new float[]{lab[0], c, h};
	}

	public static int oklchToRgb(float L, float C, float H) {
		double rad = Math.toRadians(H);
		return oklabToRgb(L, (float) (C * Math.cos(rad)), (float) (C * Math.sin(rad)));
	}

	public static boolean oklchInGamut(float L, float C, float H) {
		double rad = Math.toRadians(H);
		return oklabInGamut(L, (float) (C * Math.cos(rad)), (float) (C * Math.sin(rad)));
	}

	/** Samples a multi-stop gradient, interpolating in OKLab instead of RGB. */
	public static int sampleGradientOklab(int[] colors, float t) {
		if (colors == null || colors.length == 0) return 0xFFFFFF;
		if (colors.length == 1) return colors[0];
		float clamped = Math.max(0f, Math.min(1f, t));
		float scaled = clamped * (colors.length - 1);
		int idx = Math.min(colors.length - 2, (int) scaled);
		float f = scaled - idx;
		float[] a = rgbToOklab(colors[idx]);
		float[] b = rgbToOklab(colors[idx + 1]);
		return oklabToRgb(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f);
	}

	public static int sampleGradient(int[] colors, float t, boolean oklab) {
		return oklab ? sampleGradientOklab(colors, t) : RichTextDocument.sampleGradient(colors, t);
	}

	public static float clamp01(float v) {
		return Math.max(0f, Math.min(1f, v));
	}

	/** Black or white, whichever reads better on the given background. */
	public static int contrastText(int rgb) {
		return rgbToOklab(rgb)[0] > 0.62f ? 0xFF000000 : 0xFFFFFFFF;
	}
}
