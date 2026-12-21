/*
 * SPDX-FileCopyrightText: WitAqua
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.keyguard;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;

/**
 * Liquid-glass background for the keyguard PIN pad keys.
 *
 * A GradientDrawable so NumPadAnimator keeps animating the base
 * color and corner radius; glass highlights and a rim light are
 * drawn on top. Usable from drawable XML by class name.
 */
public class LiquidGlassDrawable extends GradientDrawable {

    /** Base fill alpha cap, so the backdrop shows through. */
    private static final float BASE_ALPHA_MAX = 0.32f;
    /** Overlay highlight boost while pressed. */
    private static final float PRESSED_BOOST = 1.6f;

    private final Paint mSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSpecularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBouncePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClipPath = new Path();
    private final RectF mRect = new RectF();
    private final Rect mShaderBounds = new Rect();

    private float mDensity = 1f;
    private int mAlpha = 255;
    private boolean mPressed;
    private boolean mLightBase;
    private boolean mShaderLightBase;

    public LiquidGlassDrawable() {
        super();
        mEdgePaint.setStyle(Paint.Style.STROKE);
        mGlowPaint.setStyle(Paint.Style.STROKE);
        mRimPaint.setStyle(Paint.Style.STROKE);
    }

    /** Density for stroke widths, when created in code. */
    public void setDensity(float density) {
        mDensity = density;
        mShaderBounds.setEmpty();
    }

    @Override
    public void inflate(Resources r, XmlPullParser parser, AttributeSet attrs,
            Resources.Theme theme) throws XmlPullParserException, IOException {
        super.inflate(r, parser, attrs, theme);
        mDensity = r.getDisplayMetrics().density;
        // XML solid color bypasses setColor; apply the same alpha cap.
        ColorStateList solid = getColor();
        if (solid != null) {
            setColor(solid.getDefaultColor());
        }
    }

    @Override
    public void setColor(int argb) {
        int alpha = Math.min(Color.alpha(argb), Math.round(BASE_ALPHA_MAX * 255f));
        super.setColor(Color.argb(alpha, Color.red(argb), Color.green(argb),
                Color.blue(argb)));
        // White highlights vanish on a light base; the rim needs a dark edge there.
        float luminance = (0.299f * Color.red(argb) + 0.587f * Color.green(argb)
                + 0.114f * Color.blue(argb)) / 255f;
        mLightBase = luminance > 0.6f;
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
        super.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean pressed = false;
        for (int s : state) {
            if (s == android.R.attr.state_pressed) {
                pressed = true;
                break;
            }
        }
        boolean changed = pressed != mPressed;
        mPressed = pressed;
        if (changed) {
            invalidateSelf();
        }
        return changed || super.onStateChange(state);
    }

    private static int white(float alpha) {
        return Color.argb(Math.round(alpha * 255f), 255, 255, 255);
    }

    private static int black(float alpha) {
        return Color.argb(Math.round(alpha * 255f), 0, 0, 0);
    }

    /** Rebuild overlay shaders when the bounds change. */
    private void ensureShaders(Rect bounds) {
        if (bounds.equals(mShaderBounds) && mLightBase == mShaderLightBase) {
            return;
        }
        mShaderBounds.set(bounds);
        mShaderLightBase = mLightBase;

        // Diagonal sheen, bright at the top-left.
        mSheenPaint.setShader(new LinearGradient(
                bounds.left, bounds.top, bounds.right, bounds.bottom,
                new int[]{white(0.28f), white(0.05f),
                        mLightBase ? black(0.08f) : white(0.06f)},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));

        // Specular highlight near the top edge.
        float cx = bounds.left + bounds.width() * 0.38f;
        float cy = bounds.top + bounds.height() * 0.08f;
        mSpecularPaint.setShader(new RadialGradient(
                cx, cy, Math.max(1f, bounds.width() * 0.45f),
                new int[]{white(0.20f), white(0f)},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));

        // Bounce light along the bottom edge.
        float bx = bounds.exactCenterX();
        float by = bounds.bottom - bounds.height() * 0.04f;
        mBouncePaint.setShader(new RadialGradient(
                bx, by, Math.max(1f, bounds.width() * 0.55f),
                new int[]{white(0.20f), white(0f)},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));

        // Soft refraction band just inside the edge.
        mEdgePaint.setShader(new LinearGradient(
                0, bounds.top, 0, bounds.bottom,
                new int[]{white(0.15f), white(0.03f),
                        mLightBase ? black(0.08f) : white(0.10f)},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        mEdgePaint.setStrokeWidth(5f * mDensity);

        // Inner glow under the rim.
        mGlowPaint.setShader(new LinearGradient(
                0, bounds.top, 0, bounds.bottom,
                new int[]{white(0.30f), white(0.05f), white(0.15f)},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        mGlowPaint.setStrokeWidth(1.2f * mDensity);

        // Bright rim light; dark bottom edge on a light base.
        mRimPaint.setShader(new LinearGradient(
                0, bounds.top, 0, bounds.bottom,
                new int[]{white(0.65f), white(0.30f), white(0.20f),
                        mLightBase ? black(0.18f) : white(0.40f)},
                new float[]{0f, 0.35f, 0.7f, 1f},
                Shader.TileMode.CLAMP));
        mRimPaint.setStrokeWidth(1.2f * mDensity);
    }

    @Override
    public void draw(Canvas canvas) {
        super.draw(canvas);

        Rect bounds = getBounds();
        if (bounds.isEmpty()) {
            return;
        }
        ensureShaders(bounds);

        float radius = Math.min(getCornerRadius(),
                Math.min(bounds.width(), bounds.height()) / 2f);
        int overlayAlpha = Math.min(255,
                Math.round(mAlpha * (mPressed ? PRESSED_BOOST : 1f)));

        int save = canvas.save();
        mRect.set(bounds);
        mClipPath.reset();
        mClipPath.addRoundRect(mRect, radius, radius, Path.Direction.CW);
        canvas.clipPath(mClipPath);

        mSheenPaint.setAlpha(overlayAlpha);
        canvas.drawRect(mRect, mSheenPaint);

        float cx = bounds.left + bounds.width() * 0.38f;
        float cy = bounds.top + bounds.height() * 0.08f;
        mSpecularPaint.setAlpha(overlayAlpha);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(1f, 0.4f);
        canvas.translate(-cx, -cy);
        canvas.drawCircle(cx, cy, Math.max(1f, bounds.width() * 0.45f),
                mSpecularPaint);
        canvas.restore();

        float bx = bounds.exactCenterX();
        float by = bounds.bottom - bounds.height() * 0.04f;
        mBouncePaint.setAlpha(overlayAlpha);
        canvas.save();
        canvas.translate(bx, by);
        canvas.scale(1f, 0.35f);
        canvas.translate(-bx, -by);
        canvas.drawCircle(bx, by, Math.max(1f, bounds.width() * 0.55f),
                mBouncePaint);
        canvas.restore();

        // Refraction band inside the edge.
        float edgeInset = 3.5f * mDensity;
        mRect.set(bounds.left + edgeInset, bounds.top + edgeInset,
                bounds.right - edgeInset, bounds.bottom - edgeInset);
        mEdgePaint.setAlpha(overlayAlpha);
        canvas.drawRoundRect(mRect, Math.max(0f, radius - edgeInset),
                Math.max(0f, radius - edgeInset), mEdgePaint);

        canvas.restoreToCount(save);

        // Inner glow, then the rim light on top.
        float glowInset = 3f * mDensity;
        mRect.set(bounds.left + glowInset, bounds.top + glowInset,
                bounds.right - glowInset, bounds.bottom - glowInset);
        mGlowPaint.setAlpha(overlayAlpha);
        canvas.drawRoundRect(mRect, Math.max(0f, radius - glowInset),
                Math.max(0f, radius - glowInset), mGlowPaint);

        float inset = 0.6f * mDensity;
        mRect.set(bounds.left + inset, bounds.top + inset,
                bounds.right - inset, bounds.bottom - inset);
        mRimPaint.setAlpha(overlayAlpha);
        canvas.drawRoundRect(mRect, Math.max(0f, radius - inset),
                Math.max(0f, radius - inset), mRimPaint);
    }
}
