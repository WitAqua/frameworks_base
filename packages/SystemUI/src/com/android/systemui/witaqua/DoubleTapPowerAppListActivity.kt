/*
 * SPDX-FileCopyrightText: WitAqua
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.witaqua

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.text.TextUtils
import android.util.IconDrawableFactory
import android.view.Gravity
import android.view.RoundedCorner
import android.view.WindowInsets
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.android.systemui.res.R

/** App shortcuts shown on double tap of the power button. */
class DoubleTapPowerAppListActivity : Activity() {

    private data class AppEntry(val component: ComponentName, val label: String)

    private var mLaunchStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw behind transparent system bars.
        window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        setContentView(buildContent())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        mLaunchStarted = false
        setContentView(buildContent())
    }

    private fun buildContent(): View {
        val night =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        // Material 3 color roles from the system palette.
        val surface =
            getColor(
                if (night) android.R.color.system_surface_container_low_dark
                else android.R.color.system_surface_container_low_light
            )
        val iconContainer =
            getColor(
                if (night) android.R.color.system_surface_container_highest_dark
                else android.R.color.system_surface_container_highest_light
            )
        val onSurface =
            getColor(
                if (night) android.R.color.system_on_surface_dark
                else android.R.color.system_on_surface_light
            )
        val onSurfaceVariant =
            getColor(
                if (night) android.R.color.system_on_surface_variant_dark
                else android.R.color.system_on_surface_variant_light
            )
        val primary =
            getColor(
                if (night) android.R.color.system_primary_dark
                else android.R.color.system_primary_light
            )

        val cardBackground =
            GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(surface)
            }
        val card =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBackground
                setPadding(dp(24), dp(24), dp(24), dp(20))
                isClickable = true
            }
        card.addView(
            TextView(this).apply {
                text = getString(R.string.double_tap_power_app_list_title)
                setTextAppearance(R.style.TextAppearance_WitAqua_DoubleTapPower_Title)
                setTextColor(onSurface)
                setPadding(dp(4), 0, dp(4), 0)
            }
        )

        val apps = loadApps()
        if (apps.isEmpty()) {
            card.addView(
                TextView(this).apply {
                    text = getString(R.string.double_tap_power_app_list_empty)
                    setTextAppearance(R.style.TextAppearance_WitAqua_DoubleTapPower_Body)
                    setTextColor(onSurfaceVariant)
                    setPadding(dp(4), dp(12), dp(4), dp(4))
                }
            )
            card.addView(
                TextView(this).apply {
                    text = getString(R.string.double_tap_power_app_list_open_settings)
                    setTextAppearance(R.style.TextAppearance_WitAqua_DoubleTapPower_Action)
                    setTextColor(primary)
                    gravity = Gravity.CENTER_VERTICAL
                    minHeight = dp(48)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    background = ripple(onSurface, dp(24))
                    setOnClickListener { openSettings() }
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        } else {
            val grid =
                GridLayout(this).apply {
                    columnCount = COLUMNS
                    setPadding(0, dp(20), 0, 0)
                }
            for (app in apps) {
                grid.addView(appCell(app, onSurface, onSurfaceVariant, iconContainer))
            }
            card.addView(
                ScrollView(this).apply {
                    isVerticalScrollBarEnabled = false
                    addView(grid)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        val root =
            FrameLayout(this).apply {
                setBackgroundColor(SCRIM_COLOR)
                setOnClickListener { finish() }
            }
        val cardParams =
            FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply {
                    gravity = Gravity.BOTTOM
                    // Equal margins so corners stay concentric with the display.
                    setMargins(dp(12), dp(12), dp(12), dp(12))
                }
        root.addView(card, cardParams)
        // Match the display corner radius, minus the margin.
        root.setOnApplyWindowInsetsListener { _, insets ->
            val displayRadius =
                insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius
                    ?: insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius
            if (displayRadius != null && displayRadius > dp(12)) {
                cardBackground.cornerRadius = (displayRadius - dp(12)).toFloat()
            }
            insets
        }
        return root
    }

    private fun appCell(
        app: AppEntry,
        onSurface: Int,
        onSurfaceVariant: Int,
        iconContainer: Int,
    ): View {
        val cell =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(10), dp(4), dp(10))
                background = ripple(onSurface, dp(24))
                setOnClickListener { launch(app.component) }
                contentDescription = app.label
            }
        val iconHolder =
            FrameLayout(this).apply {
                background =
                    GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(iconContainer)
                    }
            }
        iconHolder.addView(
            ImageView(this).apply {
                setImageDrawable(loadIcon(app.component))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                // Mask adaptive icons like the launcher does.
                clipToOutline = true
                outlineProvider =
                    object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setOval(0, 0, view.width, view.height)
                        }
                    }
            },
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER),
        )
        cell.addView(iconHolder, LinearLayout.LayoutParams(dp(64), dp(64)))
        cell.addView(
            TextView(this).apply {
                text = app.label
                setTextAppearance(R.style.TextAppearance_WitAqua_DoubleTapPower_Label)
                maxLines = 2
                gravity = Gravity.CENTER
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(onSurfaceVariant)
                setPadding(dp(2), dp(8), dp(2), 0)
            }
        )
        val width = (resources.displayMetrics.widthPixels - dp(24) - dp(48)) / COLUMNS
        cell.layoutParams = GridLayout.LayoutParams().apply { this.width = width }
        return cell
    }

    private fun ripple(onSurface: Int, cornerRadius: Int): RippleDrawable {
        val mask =
            GradientDrawable().apply {
                this.cornerRadius = cornerRadius.toFloat()
                setColor(Color.WHITE)
            }
        val rippleColor = Color.argb(0x1F, Color.red(onSurface), Color.green(onSurface),
            Color.blue(onSurface))
        return RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask)
    }

    private fun loadIcon(component: ComponentName): Drawable? {
        return try {
            val info = packageManager.getActivityInfo(component, QUERY_FLAGS)
            IconDrawableFactory.newInstance(this)
                .getBadgedIcon(info, info.applicationInfo, UserHandle.myUserId())
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun loadApps(): List<AppEntry> {
        val stored =
            Settings.Secure.getString(contentResolver, Settings.Secure.DOUBLE_TAP_POWER_APP_LIST)
                ?: return emptyList()
        val components =
            stored.split(',').mapNotNull { ComponentName.unflattenFromString(it.trim()) }
                .distinct()
        val apps = mutableListOf<AppEntry>()
        val kept = mutableListOf<ComponentName>()
        for (component in components) {
            try {
                val info = packageManager.getActivityInfo(component, QUERY_FLAGS)
                kept.add(component)
                if (apps.size < MAX_APPS) {
                    apps.add(AppEntry(component, info.loadLabel(packageManager).toString()))
                }
            } catch (e: PackageManager.NameNotFoundException) {
                // Keep disabled apps; only uninstalled ones are dropped.
                try {
                    packageManager.getActivityInfo(
                        component,
                        PackageManager.MATCH_DISABLED_COMPONENTS or QUERY_FLAGS,
                    )
                    kept.add(component)
                } catch (e2: PackageManager.NameNotFoundException) {
                    // Uninstalled since it was selected.
                }
            }
        }
        val normalized = kept.take(MAX_APPS).joinToString(",") { it.flattenToString() }
        // Before first unlock, installed apps can look missing; do not prune then.
        val userUnlocked = getSystemService(UserManager::class.java)?.isUserUnlocked == true
        if (userUnlocked && normalized != stored) {
            Settings.Secure.putString(
                contentResolver,
                Settings.Secure.DOUBLE_TAP_POWER_APP_LIST,
                normalized,
            )
        }
        return apps
    }

    private fun launch(component: ComponentName) {
        val intent =
            Intent(Intent.ACTION_MAIN)
                .setComponent(component)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
        launchAfterUnlock(intent)
    }

    private fun openSettings() {
        val intent =
            Intent(Settings.ACTION_DOUBLE_TAP_POWER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        launchAfterUnlock(intent)
    }

    private fun launchAfterUnlock(intent: Intent) {
        if (mLaunchStarted) {
            return
        }
        mLaunchStarted = true
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            startAndFinish(intent)
            return
        }
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = startAndFinish(intent)

                override fun onDismissCancelled() = finish()

                override fun onDismissError() = finish()
            },
        )
    }

    private fun startAndFinish(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // App was removed or disabled after being selected.
        }
        finish()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val COLUMNS = 4
        const val MAX_APPS = 12
        const val SCRIM_COLOR = 0x66000000
        // Include apps that are not direct boot aware, so the list also
        // works before first unlock.
        const val QUERY_FLAGS =
            PackageManager.MATCH_DIRECT_BOOT_AWARE or
                PackageManager.MATCH_DIRECT_BOOT_UNAWARE
    }
}
