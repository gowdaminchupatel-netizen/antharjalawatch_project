package com.antharjala.watch

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("anthar_jala_watch", MODE_PRIVATE) }
    private val communityLogs = mutableListOf<CommunityLog>()
    private val navButtons = mutableMapOf<Screen, TextView>()
    private val statusButtons = mutableMapOf<StressStatus, TextView>()
    private val yieldButtons = mutableMapOf<YieldStrength, TextView>()
    private val screenContent by lazy { LinearLayout(this) }

    private lateinit var authRoot: LinearLayout
    private lateinit var appRoot: LinearLayout
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var authStatus: TextView
    private lateinit var villageInput: EditText
    private lateinit var totalDepthInput: EditText
    private lateinit var waterLevelInput: EditText
    private lateinit var yearInput: EditText
    private lateinit var gpsText: TextView
    private lateinit var appStatus: TextView

    private var activeScreen = Screen.DASHBOARD
    private var authMode = AuthMode.LOGIN
    private var selectedStatus = StressStatus.GOOD
    private var selectedYield = YieldStrength.MEDIUM
    private var photoAttached = false
    private var currentLat = 12.9716
    private var currentLng = 77.5946
    private var hasRealLocation = false
    private var isLoggedIn = false
    private var communityMemberName = "Community Member"
    private var communityMemberEmail = "community.member@antharjala.org"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadSession()
        loadLogs()
        seedDataIfNeeded()
        buildRootUi()
        updateAuthMode()
        renderApp()
    }

    private fun buildRootUi() {
        val host = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AppColors.BACKGROUND)
        }

        authRoot = buildAuthScreen()
        appRoot = buildAppShell()
        host.addView(authRoot, LinearLayout.LayoutParams(-1, -1))
        host.addView(appRoot, LinearLayout.LayoutParams(-1, -1))
        setContentView(host)
    }

    private fun buildAuthScreen(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AppColors.BACKGROUND)
            setPadding(dp(28), dp(44), dp(28), dp(24))

            addView(
                circleIcon("drop", dp(140), AppColors.TEAL_GLOW, AppColors.ACCENT_GREEN),
                LinearLayout.LayoutParams(dp(140), dp(140)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(26)
                }
            )

            addView(headline("Anthar-Jala Watch", 28f))
            addView(subtle("Community Groundwater Monitoring", 14f).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(6), 0, dp(30))
            })

            val card = cardContainer()
            card.addView(
                segmentedAuthTabs(),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(24) }
            )

            card.addView(fieldLabel("EMAIL"))
            emailInput = darkInput("you@example.com", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            card.addView(emailInput)

            card.addView(fieldLabel("PASSWORD").apply {
                setPadding(0, dp(18), 0, dp(8))
            })
            passwordInput = darkInput("Min. 6 characters", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            card.addView(passwordInput)

            authStatus = subtle("", 13f).apply {
                setTextColor(AppColors.MUTED)
                setPadding(0, dp(16), 0, dp(4))
            }
            card.addView(authStatus)

            card.addView(primaryButton("Log In") { handleAuth() }.apply {
                setPadding(0, dp(16), 0, dp(16))
            }, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(14)
            })

            addView(card)
            addView(subtle("Your data is used only for community groundwater monitoring.", 12f).apply {
                setPadding(dp(8), dp(24), dp(8), 0)
            })
        }
    }

    private fun buildAppShell(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AppColors.BACKGROUND)
        }
        screenContent.orientation = LinearLayout.VERTICAL
        root.addView(screenContent, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildBottomNavigation(), LinearLayout.LayoutParams(-1, -2))
        return root
    }

    private fun buildBottomNavigation(): View {
        val items = listOf(
            Screen.DASHBOARD to "Dashboard",
            Screen.MAP to "Map",
            Screen.LOG to "Log",
            Screen.ANALYTICS to "Analytics",
            Screen.PROFILE to "Profile"
        )
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(10), dp(10), dp(14))
            background = roundedFill(AppColors.SURFACE_ALT, 0)
            items.forEach { (screen, label) ->
                val button = TextView(context).apply {
                    text = label
                    gravity = Gravity.CENTER
                    textSize = 12f
                    setPadding(dp(6), dp(10), dp(6), dp(10))
                    typeface = Typeface.DEFAULT_BOLD
                    setOnClickListener {
                        activeScreen = screen
                        renderApp()
                    }
                }
                navButtons[screen] = button
                addView(button, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }
    }

    private fun renderApp() {
        authRoot.visibility = if (isLoggedIn) View.GONE else View.VISIBLE
        appRoot.visibility = if (isLoggedIn) View.VISIBLE else View.GONE
        if (!isLoggedIn) {
            updateAuthMode()
            return
        }

        screenContent.removeAllViews()
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(26), dp(28), dp(26), dp(26))
        }
        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))
        screenContent.addView(scroll, LinearLayout.LayoutParams(-1, -1))

        when (activeScreen) {
            Screen.DASHBOARD -> buildDashboard(content)
            Screen.MAP -> buildMap(content)
            Screen.LOG -> buildLogScreen(content)
            Screen.ANALYTICS -> buildAnalytics(content)
            Screen.PROFILE -> buildProfile(content)
        }
        updateNavState()
    }

    private fun buildDashboard(parent: LinearLayout) {
        val summary = summary()
        val criticalCount = communityLogs.count { it.status == StressStatus.CRITICAL }
        val healthy = communityLogs.count { it.status == StressStatus.GOOD }
        val avgDepth = communityLogs.map { it.totalDepthMeters }.average().roundToInt()

        parent.addView(subtle("Namaste", 16f))
        parent.addView(headline(communityMemberName, 24f).apply {
            setPadding(0, dp(4), 0, dp(18))
        })

        parent.addView(horizontalActionRow())
        parent.addView(alertBanner("$criticalCount borewells in critical condition nearby"))
        parent.addView(infoStrip("Set your village in Profile to see local water stress"))

        val mainCard = cardContainer()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(headline("Village Water Stress", 18f))
        left.addView(subtle("Based on ${communityLogs.size} community logs", 14f).apply {
            setPadding(0, dp(6), 0, dp(14))
        })
        left.addView(metricLine("Avg depth: ${avgDepth}m from surface", AppColors.AMBER))
        row.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(CircleGaugeView(this).apply {
            setValue(summary.indexPercent, summary.levelLabel, summary.ringColor)
        }, LinearLayout.LayoutParams(dp(176), dp(176)))
        mainCard.addView(row)
        parent.addView(mainCard)

        val statsGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        statsGrid.addView(
            doubleStatRow(
                statCard("14", "Borewells Logged", "community verified", AppColors.ACCENT_GREEN, "drop"),
                statCard(healthy.toString(), "Healthy Wells", "${summary.goodPercent}% of total", AppColors.ACCENT_GREEN, "check")
            )
        )
        statsGrid.addView(
            doubleStatRow(
                statCard(criticalCount.toString(), "Critical / Drying", "Needs attention", AppColors.CORAL, "alert"),
                statCard("${avgDepth}m", "Avg Water Depth", "seasonal average", AppColors.AMBER, "depth")
            )
        )
        parent.addView(statsGrid)

        parent.addView(sectionHeader("Recent Community Logs", "Analytics"))
        communityLogs.take(5).forEach { log ->
            parent.addView(logCard(log))
        }
    }

    private fun buildMap(parent: LinearLayout) {
        val card = cardContainer().apply {
            setPadding(dp(0), dp(0), dp(0), dp(0))
        }
        val titleBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = roundedFill(AppColors.SURFACE, dp(22), AppColors.BORDER)
            addView(metricIcon("map", AppColors.ACCENT_GREEN))
            addView(headline("Community Heatmap", 18f).apply {
                setPadding(dp(12), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(pill("${communityLogs.size}", AppColors.ACCENT_GREEN, AppColors.TEAL_GLOW))
        }
        parent.addView(titleBar)
        parent.addView(HeatmapCardView(this).apply {
            setLogs(communityLogs)
        }, LinearLayout.LayoutParams(-1, dp(920)).apply {
            topMargin = dp(20)
        })
    }

    private fun buildLogScreen(parent: LinearLayout) {
        parent.addView(headline("Log Borewell", 28f))
        parent.addView(subtle("Your data helps map groundwater stress across the community", 15f).apply {
            setPadding(0, dp(8), 0, dp(28))
        })

        parent.addView(fieldLabel("VILLAGE / LOCALITY"))
        villageInput = darkInput("e.g. Yelahanka, Hebbal...", InputType.TYPE_CLASS_TEXT)
        parent.addView(villageInput)

        val pairRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(fieldLabel("TOTAL DEPTH (M)"))
        totalDepthInput = darkInput("e.g. 180", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        left.addView(totalDepthInput)
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        right.addView(fieldLabel("WATER LEVEL (M)"))
        waterLevelInput = darkInput("e.g. 45", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        right.addView(waterLevelInput)
        pairRow.addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        pairRow.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        parent.addView(pairRow)

        parent.addView(fieldLabel("YEAR DUG"))
        yearInput = darkInput("e.g. 2015", InputType.TYPE_CLASS_NUMBER)
        parent.addView(yearInput)

        parent.addView(fieldLabel("BOREWELL STATUS"))
        parent.addView(statusRow())

        parent.addView(fieldLabel("YIELD STRENGTH"))
        parent.addView(yieldRow())

        parent.addView(fieldLabel("GPS LOCATION"))
        gpsText = selectableCard("Capture GPS Location", AppColors.ACCENT_GREEN).apply {
            setOnClickListener { requestLocation() }
        }
        parent.addView(gpsText)

        parent.addView(fieldLabel("PHOTO (OPTIONAL)"))
        parent.addView(photoPlaceholder())

        appStatus = subtle("", 13f).apply {
            setPadding(0, dp(18), 0, dp(4))
        }
        parent.addView(appStatus)
        parent.addView(primaryButton("Submit Borewell Log") { submitLog() })
    }

    private fun buildAnalytics(parent: LinearLayout) {
        val summary = summary()
        parent.addView(headline("Analytics", 28f))
        parent.addView(subtle("Community groundwater intelligence", 15f).apply {
            setPadding(0, dp(8), 0, dp(24))
        })

        val topStats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        topStats.addView(analyticsBadge(summary.levelLabel, "Stress Level", summary.ringColor), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        topStats.addView(analyticsBadge("${summary.avgDepth}m", "Avg Water Depth", AppColors.TEXT), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
        topStats.addView(analyticsBadge("${communityLogs.count { it.status == StressStatus.CRITICAL }}", "At Risk", AppColors.CORAL), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        parent.addView(topStats)

        parent.addView(analyticsChartCard())
        parent.addView(distributionCard())
        parent.addView(villagesCard())
        parent.addView(contributorsCard())
        parent.addView(stressFormulaCard(summary))
    }

    private fun buildProfile(parent: LinearLayout) {
        val myLogs = communityLogs.count { it.contributor == communityMemberName }
        val profileCard = cardContainer()
        profileCard.addView(circleIcon("user", dp(120), AppColors.TEAL_GLOW, AppColors.ACCENT_GREEN), LinearLayout.LayoutParams(dp(120), dp(120)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(18)
        })
        profileCard.addView(headline(communityMemberName, 24f).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        profileCard.addView(subtle(communityMemberEmail, 14f).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, dp(2))
        })
        profileCard.addView(subtle("Community Water Guardian", 14f).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(18))
        })
        profileCard.addView(divider())
        profileCard.addView(profileStatsRow(myLogs))
        parent.addView(profileCard)

        parent.addView(fieldLabel("ALERT PREFERENCES"))
        parent.addView(resourceCard("Village / District Filter", "Alerts for all villages", AppColors.AMBER, "bell"))

        parent.addView(fieldLabel("ACHIEVEMENTS"))
        parent.addView(achievementCard("First Drop", "Logged your first borewell", myLogs >= 1, 1, "sprout"))
        parent.addView(achievementCard("Water Scout", "Logged 5 borewells", myLogs >= 5, 5, "drop"))
        parent.addView(achievementCard("Community Guardian", "Logged 10 borewells", myLogs >= 10, 10, "wave"))
        parent.addView(achievementCard("Village Champion", "Logged 25 borewells", myLogs >= 25, 25, "medal"))
        parent.addView(achievementCard("Water Hero", "Logged 50 borewells", myLogs >= 50, 50, "trophy"))
        parent.addView(achievementCard("Groundwater Legend", "Logged 100 borewells", myLogs >= 100, 100, "crown"))

        parent.addView(fieldLabel("RESOURCES"))
        parent.addView(resourceCard("Recharge Guide", "DIY water conservation methods", AppColors.ACCENT_GREEN, "leaf"))
        parent.addView(resourceCard("Community Heatmap", "View groundwater stress map", AppColors.ACCENT_GREEN, "map"))
        parent.addView(resourceCard("Export Community Data", "${communityLogs.size} borewell logs as CSV", AppColors.BLUE, "download"))

        parent.addView(fieldLabel("INFORMATION"))
        parent.addView(resourceCard("Privacy", "Exact GPS coordinates are blurred before display. Your data is used only for community groundwater monitoring.", AppColors.ACCENT_GREEN, "shield"))

        parent.addView(outlineButton("Sign Out") {
            isLoggedIn = false
            saveSession()
            renderApp()
        })
        parent.addView(subtle("Anthar-Jala Watch v1.0.0", 12f).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(26), 0, dp(8))
        })
    }

    private fun handleAuth() {
        hideKeyboard()
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString().trim()
        if (!email.contains("@")) {
            authStatus.text = "Enter a valid email address."
            return
        }
        if (password.length < 6) {
            authStatus.text = "Password needs at least 6 characters."
            return
        }
        communityMemberEmail = email
        communityMemberName = "Community Member"
        isLoggedIn = true
        activeScreen = Screen.DASHBOARD
        authStatus.text = if (authMode == AuthMode.LOGIN) "Welcome back." else "Account created."
        saveSession()
        renderApp()
    }

    private fun submitLog() {
        hideKeyboard()
        val village = villageInput.text.toString().trim()
        val totalDepth = totalDepthInput.text.toString().trim().toDoubleOrNull()
        val waterLevel = waterLevelInput.text.toString().trim().toDoubleOrNull()
        val year = yearInput.text.toString().trim().toIntOrNull()

        if (village.isBlank()) {
            appStatus.text = "Enter the village or locality."
            return
        }
        if (totalDepth == null || totalDepth <= 0) {
            appStatus.text = "Enter a valid total depth."
            return
        }
        if (waterLevel == null || waterLevel <= 0 || waterLevel >= totalDepth) {
            appStatus.text = "Water level should be less than total depth."
            return
        }
        if (year == null || year !in 1950..2100) {
            appStatus.text = "Enter a valid year dug."
            return
        }

        val point = obfuscate(currentLat, currentLng)
        communityLogs.add(
            0,
            CommunityLog(
                id = UUID.randomUUID().toString(),
                village = village,
                totalDepthMeters = totalDepth,
                waterLevelMeters = waterLevel,
                yearDug = year,
                status = selectedStatus,
                yieldStrength = selectedYield,
                contributor = communityMemberName,
                latitude = point.first,
                longitude = point.second,
                photoAttached = photoAttached
            )
        )
        saveLogs()
        villageInput.text.clear()
        totalDepthInput.text.clear()
        waterLevelInput.text.clear()
        yearInput.text.clear()
        selectedStatus = StressStatus.GOOD
        selectedYield = YieldStrength.MEDIUM
        photoAttached = false
        updateStatusSelection()
        updateYieldSelection()
        gpsText.text = "Capture GPS Location"
        appStatus.text = "Borewell log submitted."
        activeScreen = Screen.DASHBOARD
        renderApp()
    }

    private fun requestLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                LOCATION_REQUEST
            )
            return
        }
        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
        val providers = manager.getProviders(true)
        val latest: Location? = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

        if (latest == null) {
            hasRealLocation = false
            currentLat = 12.9716 + (communityLogs.size * 0.003)
            currentLng = 77.5946 + (communityLogs.size * 0.002)
        } else {
            hasRealLocation = true
            currentLat = latest.latitude
            currentLng = latest.longitude
        }
        val safe = obfuscate(currentLat, currentLng)
        gpsText.text = if (hasRealLocation) {
            "GPS captured ${formatNumber(safe.first, 4)}, ${formatNumber(safe.second, 4)}"
        } else {
            "Demo GPS ${formatNumber(safe.first, 4)}, ${formatNumber(safe.second, 4)}"
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == LOCATION_REQUEST && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            requestLocation()
        } else if (::gpsText.isInitialized) {
            gpsText.text = "Location permission denied"
        }
    }

    private fun loadSession() {
        isLoggedIn = prefs.getBoolean(KEY_LOGGED_IN, false)
        communityMemberName = prefs.getString(KEY_NAME, "Community Member") ?: "Community Member"
        communityMemberEmail = prefs.getString(KEY_EMAIL, "community.member@antharjala.org") ?: "community.member@antharjala.org"
    }

    private fun saveSession() {
        prefs.edit()
            .putBoolean(KEY_LOGGED_IN, isLoggedIn)
            .putString(KEY_NAME, communityMemberName)
            .putString(KEY_EMAIL, communityMemberEmail)
            .apply()
    }

    private fun seedDataIfNeeded() {
        if (communityLogs.isNotEmpty()) return
        communityLogs.addAll(
            listOf(
                CommunityLog("1", "Chikkaballapur", 150.0, 50.0, 2022, StressStatus.GOOD, YieldStrength.HIGH, "Community Member", 13.435, 77.728, false),
                CommunityLog("2", "Soladevanahalli", 180.0, 45.0, 2015, StressStatus.GOOD, YieldStrength.MEDIUM, "Community Member", 13.054, 77.501, false),
                CommunityLog("3", "Yelahanka", 180.0, 42.0, 2015, StressStatus.GOOD, YieldStrength.HIGH, "Ramesh K", 13.099, 77.597, false),
                CommunityLog("4", "Hebbal", 220.0, 160.0, 2012, StressStatus.CRITICAL, YieldStrength.LOW, "Suresh M", 13.036, 77.588, false),
                CommunityLog("5", "Mathikere", 150.0, 80.0, 2018, StressStatus.MODERATE, YieldStrength.MEDIUM, "Priya S", 13.033, 77.558, false),
                CommunityLog("6", "Indiranagar", 210.0, 170.0, 2020, StressStatus.CRITICAL, YieldStrength.LOW, "Venkat R", 12.978, 77.640, false),
                CommunityLog("7", "Koramangala", 190.0, 130.0, 2019, StressStatus.DRYING, YieldStrength.MEDIUM, "Anitha P", 12.935, 77.624, false),
                CommunityLog("8", "Rajajinagar", 160.0, 58.0, 2021, StressStatus.GOOD, YieldStrength.HIGH, "Krishna B", 12.992, 77.555, false),
                CommunityLog("9", "Basavanagudi", 170.0, 110.0, 2016, StressStatus.DRYING, YieldStrength.MEDIUM, "Manjula T", 12.943, 77.573, false),
                CommunityLog("10", "Jayanagar", 165.0, 70.0, 2017, StressStatus.MODERATE, YieldStrength.MEDIUM, "Srinivas N", 12.930, 77.583, false),
                CommunityLog("11", "Whitefield", 210.0, 175.0, 2023, StressStatus.CRITICAL, YieldStrength.LOW, "Geetha V", 12.969, 77.750, false),
                CommunityLog("12", "Malleshwaram", 145.0, 52.0, 2014, StressStatus.GOOD, YieldStrength.HIGH, "Lakshmi P", 13.003, 77.570, false),
                CommunityLog("13", "Nagawara", 172.0, 76.0, 2018, StressStatus.MODERATE, YieldStrength.MEDIUM, "Arun S", 13.042, 77.620, false),
                CommunityLog("14", "Kothnur", 185.0, 128.0, 2013, StressStatus.DRYING, YieldStrength.LOW, "Deepa M", 12.888, 77.596, false)
            )
        )
        saveLogs()
    }

    private fun loadLogs() {
        communityLogs.clear()
        val raw = prefs.getString(KEY_LOGS, "[]") ?: "[]"
        val json = JSONArray(raw)
        for (i in 0 until json.length()) {
            val item = json.getJSONObject(i)
            communityLogs.add(
                CommunityLog(
                    id = item.getString("id"),
                    village = item.getString("village"),
                    totalDepthMeters = item.getDouble("totalDepth"),
                    waterLevelMeters = item.getDouble("waterLevel"),
                    yearDug = item.getInt("yearDug"),
                    status = StressStatus.valueOf(item.getString("status")),
                    yieldStrength = YieldStrength.valueOf(item.getString("yield")),
                    contributor = item.getString("contributor"),
                    latitude = item.getDouble("lat"),
                    longitude = item.getDouble("lng"),
                    photoAttached = item.optBoolean("photoAttached", false)
                )
            )
        }
    }

    private fun saveLogs() {
        val json = JSONArray()
        communityLogs.forEach { log ->
            json.put(
                JSONObject()
                    .put("id", log.id)
                    .put("village", log.village)
                    .put("totalDepth", log.totalDepthMeters)
                    .put("waterLevel", log.waterLevelMeters)
                    .put("yearDug", log.yearDug)
                    .put("status", log.status.name)
                    .put("yield", log.yieldStrength.name)
                    .put("contributor", log.contributor)
                    .put("lat", log.latitude)
                    .put("lng", log.longitude)
                    .put("photoAttached", log.photoAttached)
            )
        }
        prefs.edit().putString(KEY_LOGS, json.toString()).apply()
    }

    private fun summary(): CommunitySummary {
        val avgDepth = communityLogs.map { it.totalDepthMeters }.average().roundToInt()
        val avgStress = communityLogs.map { it.stressRatio }.average()
        val percent = (avgStress * 100).roundToInt()
        val goodCount = communityLogs.count { it.status == StressStatus.GOOD }
        val label = when {
            percent >= 70 -> "Critical"
            percent >= 45 -> "Moderate"
            else -> "Good"
        }
        val color = when (label) {
            "Critical" -> AppColors.CORAL
            "Moderate" -> AppColors.AMBER
            else -> AppColors.ACCENT_GREEN
        }
        return CommunitySummary(percent, label, color, avgDepth, ((goodCount.toFloat() / communityLogs.size) * 100f).roundToInt())
    }

    private fun updateAuthMode() {
        if (!::passwordInput.isInitialized) return
        authStatus.text = if (authMode == AuthMode.LOGIN) {
            "Use any email and a 6+ character password."
        } else {
            "Create a local demo account to continue."
        }
    }

    private fun updateNavState() {
        navButtons.forEach { (screen, view) ->
            val active = screen == activeScreen
            view.setTextColor(if (active) AppColors.ACCENT_GREEN else AppColors.MUTED)
            view.background = if (active) roundedFill(Color.argb(22, 58, 204, 164), dp(18)) else null
        }
    }

    private fun updateStatusSelection() {
        statusButtons.forEach { (status, view) ->
            val active = status == selectedStatus
            view.setTextColor(if (active) status.color else AppColors.MUTED)
            view.background = roundedStroke(
                if (active) status.color else AppColors.BORDER,
                dp(18),
                if (active) Color.argb(18, Color.red(status.color), Color.green(status.color), Color.blue(status.color)) else AppColors.SURFACE
            )
        }
    }

    private fun updateYieldSelection() {
        yieldButtons.forEach { (yield, view) ->
            val active = yield == selectedYield
            view.setTextColor(if (active) AppColors.ACCENT_GREEN else AppColors.MUTED)
            view.background = roundedStroke(
                if (active) AppColors.ACCENT_GREEN else AppColors.BORDER,
                dp(18),
                if (active) Color.argb(18, 58, 204, 164) else AppColors.SURFACE
            )
        }
    }

    private fun segmentedAuthTabs(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val login = TextView(this).apply {
            text = "Log In"
            gravity = Gravity.CENTER
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                authMode = AuthMode.LOGIN
                updateAuthMode()
            }
        }
        val signup = TextView(this).apply {
            text = "Sign Up"
            gravity = Gravity.CENTER
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                authMode = AuthMode.SIGN_UP
                updateAuthMode()
            }
        }
        row.addView(login, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(signup, LinearLayout.LayoutParams(0, -2, 1f))
        row.post {
            login.setTextColor(if (authMode == AuthMode.LOGIN) AppColors.ACCENT_GREEN else AppColors.MUTED)
            signup.setTextColor(if (authMode == AuthMode.SIGN_UP) AppColors.ACCENT_GREEN else AppColors.MUTED)
        }
        return row
    }

    private fun horizontalActionRow(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(pill("Live", AppColors.ACCENT_GREEN, AppColors.TEAL_GLOW), LinearLayout.LayoutParams(-2, -2).apply {
                marginEnd = dp(12)
            })
            addView(iconChip("leaf", AppColors.ACCENT_GREEN))
        }
    }

    private fun alertBanner(text: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedFill(Color.argb(30, 244, 92, 79), dp(18))
            setPadding(dp(18), dp(18), dp(18), dp(18))
            addView(metricIcon("alert", AppColors.CORAL))
            addView(TextView(context).apply {
                this.text = text
                textSize = 15f
                setTextColor(AppColors.CORAL)
                setPadding(dp(12), 0, 0, 0)
            })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(20)
                bottomMargin = dp(18)
            }
        }
    }

    private fun infoStrip(text: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedStroke(AppColors.BORDER, dp(24), AppColors.SURFACE)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            addView(metricIcon("home", AppColors.SOFT_BLUE))
            addView(subtle(text, 14f).apply {
                setPadding(dp(12), 0, dp(12), 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply {
                this.text = ">"
                textSize = 18f
                setTextColor(AppColors.SOFT_BLUE)
            })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(22) }
        }
    }

    private fun statCard(value: String, label: String, subLabel: String, accent: Int, icon: String): View {
        return cardContainer().apply {
            addView(metricIcon(icon, accent))
            addView(headline(value, 28f).apply {
                setPadding(0, dp(18), 0, dp(6))
            })
            addView(subtle(label, 14f))
            addView(subtle(subLabel, 12f).apply {
                setTextColor(accent)
                setPadding(0, dp(10), 0, 0)
            })
        }
    }

    private fun doubleStatRow(left: View, right: View): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
    }

    private fun logCard(log: CommunityLog): View {
        return cardContainer().apply {
            val accent = View(context).apply {
                setBackgroundColor(log.status.color)
            }
            addView(accent, LinearLayout.LayoutParams(dp(5), -1))

            val body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(18), dp(18), dp(18))
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(headline(log.village, 18f), LinearLayout.LayoutParams(0, -2, 1f))
                        addView(pill(log.status.label, log.status.color, Color.argb(20, Color.red(log.status.color), Color.green(log.status.color), Color.blue(log.status.color))))
                    }
                )

                val values = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(18), 0, dp(14))
                    addView(logMetric("${log.totalDepthMeters.roundToInt()}m", "Total Depth"), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(logMetric("${log.waterLevelMeters.roundToInt()}m", "Water Level", log.status.color), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(logMetric("${(log.stressRatio * 100).roundToInt()}%", "Stress"), LinearLayout.LayoutParams(0, -2, 1f))
                }
                addView(values)

                val footer = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(subtle("By ${log.contributor} \u00b7 ${log.yearDug}", 12f), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(metricLine("${log.yieldStrength.label.lowercase(Locale.US)} yield", log.yieldStrength.color))
                }
                addView(footer)
            }
            addView(body, LinearLayout.LayoutParams(-1, -2))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
    }

    private fun analyticsChartCard(): View {
        return cardContainer().apply {
            addView(metricLine("Monthly Water Depth Trend", AppColors.ACCENT_GREEN, true))
            addView(subtle("Average depth from surface (meters) \u2014 seasonal pattern", 13f).apply {
                setPadding(0, dp(10), 0, dp(16))
            })
            addView(AnalyticsBarsView(context), LinearLayout.LayoutParams(-1, dp(180)))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) }
        }
    }

    private fun distributionCard(): View {
        val counts = StressStatus.entries.associateWith { status -> communityLogs.count { it.status == status } }
        return cardContainer().apply {
            addView(metricLine("Borewell Status Distribution", AppColors.BLUE, true))
            addView(subtle("${communityLogs.size} community logs", 13f).apply {
                setPadding(0, dp(10), 0, dp(16))
            })
            StressStatus.entries.forEach { status ->
                val count = counts[status] ?: 0
                addView(progressRow(status.label, count, communityLogs.size, status.color))
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) }
        }
    }

    private fun villagesCard(): View {
        val grouped = communityLogs.groupBy { it.village }.toList().sortedByDescending { it.second.size }.take(5)
        return cardContainer().apply {
            addView(metricLine("Top Active Villages", AppColors.ACCENT_GREEN, true))
            addView(subtle("Communities with the most logs", 13f).apply {
                setPadding(0, dp(10), 0, dp(16))
            })
            grouped.forEach { (village, logs) ->
                addView(progressRow(village, logs.size, grouped.maxOf { it.second.size }, AppColors.ACCENT_GREEN, showPercent = false))
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) }
        }
    }

    private fun contributorsCard(): View {
        val grouped = communityLogs.groupBy { it.contributor }.toList().sortedByDescending { it.second.size }.take(10)
        return cardContainer().apply {
            addView(metricLine("Top Contributors", AppColors.AMBER, true))
            addView(subtle("Community members ranked by borewell logs", 13f).apply {
                setPadding(0, dp(10), 0, dp(16))
            })
            grouped.forEachIndexed { index, entry ->
                val accent = when (index) {
                    0 -> Color.rgb(244, 214, 31)
                    1 -> Color.rgb(212, 216, 224)
                    2 -> Color.rgb(217, 132, 52)
                    else -> AppColors.ACCENT_GREEN
                }
                addView(progressRow("${index + 1}. ${entry.first}", entry.second.size, grouped.first().second.size, accent, showPercent = false, suffix = if (entry.second.size == 1) "1 log" else "${entry.second.size} logs"))
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) }
        }
    }

    private fun stressFormulaCard(summary: CommunitySummary): View {
        return cardContainer().apply {
            addView(metricLine("Water Stress Index", AppColors.AMBER, true))
            addView(subtle("WaterStressIndex = (CurrentDepth \u00f7 TotalDepth) \u00d7 SeasonalFactor", 13f).apply {
                setPadding(0, dp(10), 0, dp(16))
                setTypeface(typeface, Typeface.ITALIC)
            })
            addView(progressOnly(summary.indexPercent, summary.ringColor))
            addView(headline("Current index: ${summary.indexPercent}% \u2014 ${summary.levelLabel}", 16f).apply {
                setTextColor(summary.ringColor)
                setPadding(0, dp(14), 0, 0)
            })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) }
        }
    }

    private fun statusRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        StressStatus.entries.forEachIndexed { index, status ->
            val chip = choiceChip(status.label, status.color).apply {
                setOnClickListener {
                    selectedStatus = status
                    updateStatusSelection()
                }
            }
            statusButtons[status] = chip
            row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index > 0) marginStart = dp(8)
            })
        }
        updateStatusSelection()
        return row
    }

    private fun yieldRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        YieldStrength.entries.forEachIndexed { index, yield ->
            val chip = choiceChip(yield.label, AppColors.ACCENT_GREEN).apply {
                setOnClickListener {
                    selectedYield = yield
                    updateYieldSelection()
                }
            }
            yieldButtons[yield] = chip
            row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index > 0) marginStart = dp(8)
            })
        }
        updateYieldSelection()
        return row
    }

    private fun photoPlaceholder(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(160)
            background = roundedDashed()
            setOnClickListener {
                photoAttached = !photoAttached
                appStatus.text = if (photoAttached) "Demo photo attached." else "Photo removed."
            }
            addView(metricIcon("camera", AppColors.SOFT_BLUE))
            addView(subtle("Add Photo", 14f).apply {
                setPadding(0, dp(12), 0, 0)
            })
        }
    }

    private fun profileStatsRow(myLogs: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row.addView(profileMetric(myLogs.toString(), "My Logs"), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(profileMetric(communityLogs.size.toString(), "Community"), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(profileMetric(communityLogs.count { it.status == StressStatus.GOOD }.toString(), "Healthy", AppColors.ACCENT_GREEN), LinearLayout.LayoutParams(0, -2, 1f))
        return row
    }

    private fun resourceCard(title: String, subtitle: String, accent: Int, icon: String): View {
        return cardContainer().apply {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(metricIcon(icon, accent))
                val textCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(headline(title, 16f))
                    addView(subtle(subtitle, 13f).apply {
                        setPadding(0, dp(6), 0, 0)
                    })
                }
                addView(textCol, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(14)
                })
                addView(TextView(context).apply {
                    text = ">"
                    textSize = 18f
                    setTextColor(AppColors.SOFT_BLUE)
                })
            }
            addView(row)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
    }

    private fun achievementCard(title: String, subtitle: String, unlocked: Boolean, target: Int, icon: String): View {
        return cardContainer().apply {
            alpha = if (unlocked) 1f else 0.38f
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(metricIcon(icon, if (unlocked) AppColors.ACCENT_GREEN else AppColors.MUTED))
                val textCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(headline(title, 16f))
                    addView(subtle(subtitle, 13f).apply {
                        setPadding(0, dp(6), 0, 0)
                    })
                }
                addView(textCol, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(14)
                })
                addView(TextView(context).apply {
                    text = if (unlocked) "✓" else target.toString()
                    textSize = 16f
                    setTextColor(if (unlocked) AppColors.ACCENT_GREEN else AppColors.MUTED)
                    typeface = Typeface.DEFAULT_BOLD
                })
            }
            addView(row)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
    }

    private fun sectionHeader(title: String, action: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(headline(title, 18f), LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply {
                text = action
                textSize = 15f
                setTextColor(AppColors.ACCENT_GREEN)
            })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(10)
                bottomMargin = dp(16)
            }
        }
    }

    private fun metricLine(text: String, color: Int, bold: Boolean = false): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun analyticsBadge(value: String, label: String, color: Int): View {
        return cardContainer().apply {
            minimumHeight = dp(106)
            gravity = Gravity.CENTER
            addView(headline(value, 18f).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setTextColor(color)
            })
            addView(subtle(label, 13f).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(10), 0, 0)
            })
        }
    }

    private fun progressRow(label: String, value: Int, total: Int, color: Int, showPercent: Boolean = true, suffix: String = ""): View {
        val percent = if (total == 0) 0 else ((value.toFloat() / total.toFloat()) * 100f).roundToInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = label
                textSize = 14f
                setTextColor(AppColors.TEXT)
            }, LinearLayout.LayoutParams(dp(150), -2))
            addView(progressOnly(percent, color), LinearLayout.LayoutParams(0, dp(12), 1f).apply {
                marginStart = dp(8)
                marginEnd = dp(14)
            })
            addView(TextView(context).apply {
                text = if (suffix.isNotBlank()) suffix else if (showPercent) "$value ($percent%)" else value.toString()
                textSize = 13f
                setTextColor(AppColors.MUTED)
            })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
    }

    private fun progressOnly(percent: Int, color: Int): View {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundedFill(AppColors.TRACK, dp(999))
            minimumHeight = dp(12)
        }
        val bar = View(this).apply {
            background = roundedFill(color, dp(999))
        }
        outer.addView(bar, LinearLayout.LayoutParams(0, -1, max(0.06f, percent / 100f)))
        outer.addView(View(this), LinearLayout.LayoutParams(0, -1, max(0.06f, 1f - (percent / 100f))))
        return outer
    }

    private fun profileMetric(value: String, label: String, color: Int = AppColors.TEXT): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(headline(value, 26f).apply {
                setTextColor(color)
            })
            addView(subtle(label, 13f).apply {
                setPadding(0, dp(8), 0, 0)
            })
        }
    }

    private fun logMetric(value: String, label: String, valueColor: Int = AppColors.TEXT): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(headline(value, 18f).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setTextColor(valueColor)
            })
            addView(subtle(label, 12f).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            })
        }
    }

    private fun cardContainer(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedStroke(AppColors.BORDER, dp(26), AppColors.SURFACE)
            setPadding(dp(22), dp(22), dp(22), dp(22))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) }
        }
    }

    private fun headline(text: String, size: Float): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(AppColors.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun subtle(text: String, size: Float): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(AppColors.MUTED)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
    }

    private fun fieldLabel(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(AppColors.SOFT_BLUE)
            setPadding(0, dp(12), 0, dp(8))
        }
    }

    private fun darkInput(hint: String, inputType: Int): EditText {
        return EditText(this).apply {
            this.hint = hint
            this.inputType = inputType
            setTextColor(AppColors.TEXT)
            setHintTextColor(AppColors.MUTED)
            textSize = 15f
            background = roundedStroke(AppColors.BORDER, dp(18), AppColors.INPUT)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }.also { field ->
            (field.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = dp(10)
        }
    }

    private fun primaryButton(text: String, action: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = roundedFill(AppColors.ACCENT_GREEN, dp(20))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setOnClickListener { action() }
        }
    }

    private fun outlineButton(text: String, action: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(AppColors.CORAL)
            background = roundedStroke(AppColors.CORAL, dp(20), AppColors.BACKGROUND)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setOnClickListener { action() }
        }
    }

    private fun pill(text: String, color: Int, backgroundColor: Int): TextView {
        return TextView(this).apply {
            this.text = "\u25cf $text"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color)
            background = roundedFill(backgroundColor, dp(18))
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
    }

    private fun iconChip(icon: String, color: Int): View {
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = roundedFill(AppColors.SURFACE, dp(18))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(metricIcon(icon, color))
        }
    }

    private fun choiceChip(text: String, color: Int): TextView {
        return TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(14), dp(12), dp(14))
            background = roundedStroke(AppColors.BORDER, dp(18), AppColors.SURFACE)
            setTextColor(color)
        }
    }

    private fun selectableCard(text: String, accent: Int): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(AppColors.TEXT)
            background = roundedStroke(AppColors.BORDER, dp(18), AppColors.SURFACE)
            setPadding(dp(20), dp(22), dp(20), dp(22))
            setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
        }
    }

    private fun metricIcon(name: String, color: Int): TextView {
        val glyph = when (name) {
            "drop" -> "\uD83D\uDCA7"
            "check" -> "\u2714"
            "alert" -> "\u26A0"
            "depth" -> "\u2193"
            "map" -> "\uD83D\uDDFA"
            "camera" -> "\uD83D\uDCF7"
            "bell" -> "\uD83D\uDD14"
            "leaf" -> "\uD83C\uDF3F"
            "download" -> "\u2B07"
            "shield" -> "\uD83D\uDEE1"
            "sprout" -> "\uD83C\uDF31"
            "wave" -> "\uD83C\uDF0A"
            "medal" -> "\uD83C\uDFC5"
            "trophy" -> "\uD83C\uDFC6"
            "crown" -> "\uD83D\uDC51"
            "user" -> "\uD83D\uDC64"
            "home" -> "\u2302"
            else -> "\u25CF"
        }
        return TextView(this).apply {
            text = glyph
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(color)
            background = roundedFill(Color.argb(18, Color.red(color), Color.green(color), Color.blue(color)), dp(16))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
    }

    private fun circleIcon(name: String, size: Int, backgroundColor: Int, color: Int): View {
        return TextView(this).apply {
            text = if (name == "drop") "\uD83D\uDCA7" else "\uD83D\uDC64"
            textSize = 42f
            gravity = Gravity.CENTER
            setTextColor(color)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(backgroundColor)
            }
        }
    }

    private fun divider(): View {
        return View(this).apply {
            setBackgroundColor(AppColors.BORDER)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { bottomMargin = dp(18) }
        }
    }

    private fun roundedFill(color: Int, radius: Int, stroke: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius.toFloat()
            setColor(color)
            stroke?.let { setStroke(dp(1), it) }
        }
    }

    private fun roundedStroke(strokeColor: Int, radius: Int, fillColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius.toFloat()
            setColor(fillColor)
            setStroke(dp(1), strokeColor)
        }
    }

    private fun roundedDashed(): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(AppColors.SURFACE)
            setStroke(dp(1), AppColors.BORDER, dp(7).toFloat(), dp(5).toFloat())
        }
    }

    private fun formatNumber(value: Double, decimals: Int): String = "%.${decimals}f".format(Locale.US, value)

    private fun obfuscate(lat: Double, lng: Double): Pair<Double, Double> {
        val grid = 0.003
        return Pair((lat / grid).roundToInt() * grid, (lng / grid).roundToInt() * grid)
    }

    private fun hideKeyboard() {
        val inputManager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        inputManager.hideSoftInputFromWindow(screenContent.windowToken, 0)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val LOCATION_REQUEST = 76
        private const val KEY_LOGGED_IN = "logged_in"
        private const val KEY_NAME = "member_name"
        private const val KEY_EMAIL = "member_email"
        private const val KEY_LOGS = "community_logs"
    }
}

private class CircleGaugeView(context: Context) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 24f
        color = AppColors.TRACK
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 24f
        color = AppColors.AMBER
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = AppColors.TEXT
        typeface = Typeface.DEFAULT_BOLD
    }

    private var value = 50
    private var label = "Moderate"

    fun setValue(percent: Int, label: String, color: Int) {
        value = percent
        this.label = label
        valuePaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        val rect = RectF(26f, 26f, size - 26f, size - 26f)
        canvas.drawArc(rect, 135f, 270f, false, trackPaint)
        canvas.drawArc(rect, 135f, 270f * (value / 100f), false, valuePaint)
        textPaint.textSize = 56f
        textPaint.color = valuePaint.color
        canvas.drawText("$value%", width / 2f, height / 2f + 12f, textPaint)
        textPaint.textSize = 24f
        textPaint.color = AppColors.MUTED
        canvas.drawText(label, width / 2f, height / 2f + 54f, textPaint)
    }
}

private class AnalyticsBarsView(context: Context) : View(context) {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val values = listOf(38, 42, 48, 55, 62, 71, 68, 58, 50, 44, 39, 36)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AppColors.TRACK }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AppColors.ACCENT_GREEN }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AppColors.MUTED
        textAlign = Paint.Align.CENTER
        textSize = 24f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val columnWidth = width / values.size.toFloat()
        val chartBottom = height - 36f
        values.forEachIndexed { index, value ->
            val left = index * columnWidth + 10f
            val right = left + columnWidth - 18f
            val top = 20f + (100 - value) * 0.8f
            canvas.drawRoundRect(RectF(left, 20f, right, chartBottom), 16f, 16f, trackPaint)
            canvas.drawRoundRect(RectF(left, top, right, chartBottom), 16f, 16f, barPaint)
            canvas.drawText(value.toString(), (left + right) / 2f, 16f, textPaint)
            canvas.drawText(months[index], (left + right) / 2f, height.toFloat(), textPaint)
        }
    }
}

private class HeatmapCardView(context: Context) : View(context) {
    private val logs = mutableListOf<CommunityLog>()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 63, 79, 111)
        strokeWidth = 6f
        style = Paint.Style.STROKE
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(185, 19, 41, 56)
        textSize = 66f
    }
    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AppColors.SURFACE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AppColors.TEXT
        textSize = 34f
        typeface = Typeface.DEFAULT_BOLD
    }

    fun setLogs(items: List<CommunityLog>) {
        logs.clear()
        logs.addAll(items)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(244, 241, 232))
        drawMapTexture(canvas)
        drawRoads(canvas)
        drawHeader(canvas)
        drawMarkers(canvas)
        drawLegend(canvas)
    }

    private fun drawMapTexture(canvas: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(18) { index ->
            val x = ((index * 97) % max(1, width)).toFloat()
            val y = ((index * 181) % max(1, height)).toFloat()
            val path = Path().apply {
                moveTo(x, y)
                lineTo(x + 36f, y + 12f)
                lineTo(x + 14f, y + 42f)
                lineTo(x - 10f, y + 22f)
                close()
            }
            paint.color = if (index % 2 == 0) Color.argb(120, 154, 223, 242) else Color.argb(120, 170, 239, 196)
            canvas.drawPath(path, paint)
        }
    }

    private fun drawRoads(canvas: Canvas) {
        val path = Path().apply {
            moveTo(width * 0.18f, height * 0.36f)
            cubicTo(width * 0.36f, height * 0.24f, width * 0.55f, height * 0.48f, width * 0.84f, height * 0.31f)
            moveTo(width * 0.14f, height * 0.62f)
            cubicTo(width * 0.40f, height * 0.54f, width * 0.60f, height * 0.78f, width * 0.88f, height * 0.58f)
            moveTo(width * 0.55f, 0f)
            lineTo(width * 0.52f, height.toFloat())
        }
        canvas.drawPath(path, linePaint)
        labelPaint.textSize = 74f
        canvas.drawText("Bengaluru", width * 0.20f, height * 0.58f, labelPaint)
    }

    private fun drawHeader(canvas: Canvas) {
        val rect = RectF(30f, 24f, width - 30f, 116f)
        canvas.drawRoundRect(rect, 26f, 26f, chipPaint)
        textPaint.color = AppColors.TEXT
        canvas.drawText("Community Heatmap", 92f, 82f, textPaint)
        fillPaint.color = AppColors.ACCENT_GREEN
        canvas.drawCircle(rect.right - 42f, 70f, 24f, fillPaint)
        textPaint.textSize = 24f
        canvas.drawText(logs.size.toString(), rect.right - 55f, 78f, textPaint)
    }

    private fun drawMarkers(canvas: Canvas) {
        if (logs.isEmpty()) return
        val latMin = logs.minOf { it.latitude }
        val latMax = logs.maxOf { it.latitude }
        val lngMin = logs.minOf { it.longitude }
        val lngMax = logs.maxOf { it.longitude }

        logs.forEach { log ->
            val x = mapPoint(log.longitude, lngMin, lngMax, width * 0.08f, width * 0.92f)
            val y = mapPoint(log.latitude, latMin, latMax, height * 0.86f, height * 0.18f)
            fillPaint.shader = RadialGradient(
                x,
                y,
                44f,
                intArrayOf(Color.argb(58, Color.red(log.status.color), Color.green(log.status.color), Color.blue(log.status.color)), Color.argb(0, 0, 0, 0)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(x, y, 44f, fillPaint)
            fillPaint.shader = null
            fillPaint.color = Color.WHITE
            canvas.drawCircle(x, y, 13f, fillPaint)
            fillPaint.color = log.status.color
            canvas.drawCircle(x, y, 9f, fillPaint)
        }
    }

    private fun drawLegend(canvas: Canvas) {
        val box = RectF(34f, height - 126f, width - 34f, height - 36f)
        canvas.drawRoundRect(box, 28f, 28f, chipPaint)
        val legend = listOf(
            StressStatus.GOOD.label to StressStatus.GOOD.color,
            StressStatus.MODERATE.label to StressStatus.MODERATE.color,
            StressStatus.DRYING.label to StressStatus.DRYING.color,
            StressStatus.CRITICAL.label to StressStatus.CRITICAL.color
        )
        var x = box.left + 30f
        textPaint.textSize = 26f
        legend.forEach { (label, color) ->
            fillPaint.color = color
            canvas.drawCircle(x, box.centerY(), 11f, fillPaint)
            canvas.drawText(label, x + 20f, box.centerY() + 8f, textPaint)
            x += 150f
        }
    }

    private fun mapPoint(value: Double, min: Double, max: Double, outMin: Float, outMax: Float): Float {
        if (abs(max - min) < 0.00001) return (outMin + outMax) / 2f
        val percent = ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f)
        return outMin + (outMax - outMin) * percent
    }
}

private data class CommunityLog(
    val id: String,
    val village: String,
    val totalDepthMeters: Double,
    val waterLevelMeters: Double,
    val yearDug: Int,
    val status: StressStatus,
    val yieldStrength: YieldStrength,
    val contributor: String,
    val latitude: Double,
    val longitude: Double,
    val photoAttached: Boolean
) {
    val stressRatio: Double
        get() = (waterLevelMeters / totalDepthMeters).coerceIn(0.0, 1.0)
}

private data class CommunitySummary(
    val indexPercent: Int,
    val levelLabel: String,
    val ringColor: Int,
    val avgDepth: Int,
    val goodPercent: Int
)

private enum class Screen {
    DASHBOARD,
    MAP,
    LOG,
    ANALYTICS,
    PROFILE
}

private enum class AuthMode {
    LOGIN,
    SIGN_UP
}

private enum class YieldStrength(val label: String, val color: Int) {
    HIGH("High", AppColors.ACCENT_GREEN),
    MEDIUM("Medium", AppColors.AMBER),
    LOW("Low", AppColors.CORAL)
}

private enum class StressStatus(val label: String, val color: Int) {
    GOOD("Good", AppColors.ACCENT_GREEN),
    MODERATE("Moderate", AppColors.AMBER),
    DRYING("Drying", AppColors.ORANGE),
    CRITICAL("Critical", AppColors.CORAL)
}

private object AppColors {
    const val BACKGROUND = -15722477
    const val SURFACE = -15194836
    const val SURFACE_ALT = -15392236
    const val INPUT = -15985375
    const val BORDER = -13676871
    const val TRACK = -13083226
    const val TEXT = -328966
    const val MUTED = -7228996
    const val SOFT_BLUE = -10187229
    const val ACCENT_GREEN = -12858204
    const val TEAL_GLOW = -15513533
    const val AMBER = -1563334
    const val ORANGE = -36864
    const val CORAL = -40145
    const val BLUE = -12098906
}
