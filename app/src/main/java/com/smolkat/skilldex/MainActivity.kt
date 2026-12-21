package com.smolkat.skilldex

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.smolkat.skilldex.data.AppController
import com.smolkat.skilldex.ui.GoalsScreen
import com.smolkat.skilldex.ui.Palette
import com.smolkat.skilldex.ui.ProfileScreen
import com.smolkat.skilldex.ui.ProfitScreen
import com.smolkat.skilldex.ui.SkillsScreen
import com.smolkat.skilldex.ui.UiTheme

class MainActivity : Activity(), AppController.Listener {

    private lateinit var controller: AppController
    private lateinit var skillsScreen: SkillsScreen
    private lateinit var profitScreen: ProfitScreen
    private lateinit var goalsScreen: GoalsScreen
    private lateinit var profileScreen: ProfileScreen

    private lateinit var rootFrame: LinearLayout
    private lateinit var contentHost: FrameLayout
    private lateinit var busyBar: TextView
    private lateinit var navDivider: View
    private lateinit var navBar: LinearLayout

    private var activeTab: Int = 0
    private val navIcons = mutableListOf<ImageView>()
    private val navLabels = mutableListOf<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        controller = AppController(applicationContext)
        skillsScreen = SkillsScreen(this, controller)
        profitScreen = ProfitScreen(this, controller)
        goalsScreen = GoalsScreen(this, controller)
        profileScreen = ProfileScreen(this, controller)

        rootFrame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Edge-to-edge inset padding
        rootFrame.setOnApplyWindowInsetsListener { v, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                top = bars.top
                bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            v.setPadding(0, top, 0, bottom)
            insets
        }

        busyBar = TextView(this).apply {
            visibility = View.GONE
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, UiTheme.dp(this@MainActivity, 5f), 0, UiTheme.dp(this@MainActivity, 5f))
        }
        rootFrame.addView(busyBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        contentHost = FrameLayout(this)
        rootFrame.addView(contentHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        navDivider = View(this)
        rootFrame.addView(navDivider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 1f).coerceAtLeast(1)))

        navBar = buildBottomNav()
        rootFrame.addView(navBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 60f)))

        setContentView(rootFrame)
        controller.addListener(this)
        renderAll()

        // Silently pull fresh live GE prices once on launch if older than 15 minutes
        val ageMs = System.currentTimeMillis() - controller.pricesUpdatedAtMs
        if (ageMs > 15L * 60L * 1000L) {
            controller.refreshLivePrices()
        }
    }

    private fun buildBottomNav(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabs = listOf(
            "Skills" to R.drawable.ic_tab_skills,
            "Profit" to R.drawable.ic_tab_profit,
            "Goals" to R.drawable.ic_tab_goals,
            "Profile" to R.drawable.ic_tab_profile
        )
        tabs.forEachIndexed { idx, (label, iconRes) ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, UiTheme.dp(this@MainActivity, 6f), 0, UiTheme.dp(this@MainActivity, 6f))
                setOnClickListener {
                    if (activeTab == idx && idx == 0 && skillsScreen.isInPlanner()) {
                        skillsScreen.closePlanner()
                    }
                    activeTab = idx
                    renderAll()
                }
            }
            val iv = ImageView(this).apply {
                setImageResource(iconRes)
            }
            val tv = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                maxLines = 1
            }
            item.addView(iv, LinearLayout.LayoutParams(UiTheme.dp(this, 22f), UiTheme.dp(this, 22f)))
            item.addView(UiTheme.spacer(this, 3f))
            item.addView(tv)
            navIcons.add(iv)
            navLabels.add(tv)
            bar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        return bar
    }

    private fun renderAll() {
        val s = controller.settings
        val palette = UiTheme.resolve(this, s.themeMode, s.accentPalette)
        applySystemBars(palette)

        rootFrame.setBackgroundColor(palette.bg)
        navDivider.setBackgroundColor(palette.border)
        navBar.setBackgroundColor(palette.surface)

        if (controller.isBusy) {
            busyBar.visibility = View.VISIBLE
            busyBar.text = controller.busyLabel
            busyBar.setBackgroundColor(palette.accent)
            busyBar.setTextColor(palette.onAccent)
        } else {
            busyBar.visibility = View.GONE
        }

        navIcons.forEachIndexed { idx, iv ->
            val sel = idx == activeTab
            val c = if (sel) palette.accent else palette.textMuted
            iv.imageTintList = ColorStateList.valueOf(c)
            navLabels[idx].setTextColor(c)
            navLabels[idx].typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        val activeView: View = when (activeTab) {
            0 -> {
                skillsScreen.render(palette)
                skillsScreen.root
            }
            1 -> {
                profitScreen.render(palette)
                profitScreen.root
            }
            2 -> {
                goalsScreen.render(palette)
                goalsScreen.root
            }
            else -> {
                profileScreen.render(palette)
                profileScreen.root
            }
        }
        if (contentHost.childCount != 1 || contentHost.getChildAt(0) !== activeView) {
            contentHost.removeAllViews()
            contentHost.addView(
                activeView,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
        }
    }

    private fun applySystemBars(palette: Palette) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val appearance = if (palette.isLight) mask else 0
            window.insetsController?.setSystemBarsAppearance(appearance, mask)
        } else {
            @Suppress("DEPRECATION")
            var flags = window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            flags = if (palette.isLight) {
                flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            } else {
                flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (activeTab == 0 && skillsScreen.closePlanner()) {
            renderAll()
            return
        }
        if (activeTab != 0) {
            activeTab = 0
            renderAll()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onStateChanged() {
        renderAll()
    }

    override fun onToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onNavigateToSkill(skill: String, targetLevel: Int, goalLabel: String?) {
        activeTab = 0
        skillsScreen.openSkill(skill, targetLevel, goalLabel)
        renderAll()
    }

    override fun onDestroy() {
        controller.removeListener(this)
        controller.shutdown()
        super.onDestroy()
    }
}
