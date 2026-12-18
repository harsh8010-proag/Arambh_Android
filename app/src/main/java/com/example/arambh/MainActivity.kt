package com.example.arambh

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.IdRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.arambh.databinding.ActivityMainBinding
import com.example.arambh.notifications.NotificationHelper
import com.example.arambh.notifications.TimerAlarmPayload
import com.example.arambh.notifications.TimerAlarmService
import com.example.arambh.notifications.TimerAlarmState
import com.example.arambh.ui.home.HomeFragment
import com.example.arambh.ui.schedule.ScheduleFragment
import com.example.arambh.ui.tasks.TasksFragment
import com.example.arambh.ui.timer.TimerFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    @IdRes
    private var selectedTabId: Int = R.id.nav_home

    private var activeAlarmDialog: AlertDialog? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Permission result handled gracefully by fragments as well.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NotificationHelper.ensureChannels(this)
        requestNotificationPermissionIfNeeded()
        applySystemBarInsets()

        val intentTab = tabIdFromIntent(intent)
        selectedTabId = intentTab ?: savedInstanceState?.getInt(KEY_SELECTED_TAB_ID) ?: R.id.nav_home
        setupBottomNavigation()

        if (savedInstanceState == null) {
            showFragmentForTab(selectedTabId)
        } else {
            syncVisibleFragment(selectedTabId)
        }

        observeActiveTimerAlarm()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tabIdFromIntent(intent)?.let { targetTab ->
            openTab(targetTab)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SELECTED_TAB_ID, selectedTabId)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.hasNotificationPermission(this)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun observeActiveTimerAlarm() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                TimerAlarmState.activeAlarm.collect { payload ->
                    if (payload != null) {
                        showTimerCompleteDialog(payload)
                    } else {
                        activeAlarmDialog?.dismiss()
                        activeAlarmDialog = null
                    }
                }
            }
        }
    }

    private fun showTimerCompleteDialog(payload: TimerAlarmPayload) {
        if (activeAlarmDialog?.isShowing == true) return

        val message = if (payload.isFocusMode) {
            getString(
                R.string.timer_complete_dialog_focus_msg,
                payload.durationMinutes,
                payload.subjectName ?: getString(R.string.app_name)
            )
        } else {
            getString(R.string.timer_complete_dialog_break_msg, payload.durationMinutes)
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.timer_complete_dialog_title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_ok_stop_sound) { _, _ ->
                TimerAlarmService.stopAlarm(this)
            }

        if (payload.isFocusMode) {
            builder.setNeutralButton(R.string.btn_start_break) { _, _ ->
                TimerAlarmService.stopAlarm(this)
                openTab(R.id.nav_timer)
                supportFragmentManager.executePendingTransactions()
                (supportFragmentManager.findFragmentByTag(TAG_TIMER) as? TimerFragment)
                    ?.startQuickBreakFromDialog()
            }
        }

        activeAlarmDialog = builder.show()
    }

    private fun tabIdFromIntent(intent: Intent?): Int? {
        return when (intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)) {
            NotificationHelper.TAB_TIMER -> R.id.nav_timer
            NotificationHelper.TAB_TASKS -> R.id.nav_tasks
            else -> null
        }
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.navHostContainer.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                0
            )
            binding.bottomNavigation.setPadding(
                systemBars.left,
                0,
                systemBars.right,
                systemBars.bottom
            )
            insets
        }
    }

    fun openTab(@IdRes tabId: Int) {
        if (binding.bottomNavigation.selectedItemId != tabId) {
            binding.bottomNavigation.selectedItemId = tabId
        } else {
            selectedTabId = tabId
            showFragmentForTab(tabId)
        }
    }

    private fun setupBottomNavigation() {
        binding.bottomNavigation.selectedItemId = selectedTabId
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            selectedTabId = item.itemId
            showFragmentForTab(item.itemId)
            true
        }
        binding.bottomNavigation.setOnItemReselectedListener { item ->
            selectedTabId = item.itemId
            showFragmentForTab(item.itemId)
        }
    }

    private fun showFragmentForTab(@IdRes tabId: Int) {
        val targetTag = tagForTab(tabId)
        val transaction = supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)

        supportFragmentManager.fragments.forEach { existing ->
            if (existing.id == R.id.navHostContainer && existing.tag != targetTag) {
                transaction.hide(existing)
            }
        }

        val targetFragment = supportFragmentManager.findFragmentByTag(targetTag)
        if (targetFragment == null) {
            transaction.add(R.id.navHostContainer, createFragmentForTab(tabId), targetTag)
        } else {
            transaction.show(targetFragment)
        }

        transaction.commit()
    }

    private fun syncVisibleFragment(@IdRes activeTabId: Int) {
        val activeTag = tagForTab(activeTabId)
        val transaction = supportFragmentManager.beginTransaction()

        ALL_TAGS.forEach { tag ->
            supportFragmentManager.findFragmentByTag(tag)?.let { fragment ->
                if (tag == activeTag) {
                    transaction.show(fragment)
                } else {
                    transaction.hide(fragment)
                }
            }
        }

        if (supportFragmentManager.findFragmentByTag(activeTag) == null) {
            transaction.add(R.id.navHostContainer, createFragmentForTab(activeTabId), activeTag)
        }

        transaction.commit()
    }

    private fun tagForTab(@IdRes tabId: Int): String = when (tabId) {
        R.id.nav_home -> TAG_HOME
        R.id.nav_tasks -> TAG_TASKS
        R.id.nav_schedule -> TAG_SCHEDULE
        R.id.nav_timer -> TAG_TIMER
        else -> TAG_HOME
    }

    private fun createFragmentForTab(@IdRes tabId: Int): Fragment = when (tabId) {
        R.id.nav_home -> HomeFragment()
        R.id.nav_tasks -> TasksFragment()
        R.id.nav_schedule -> ScheduleFragment()
        R.id.nav_timer -> TimerFragment()
        else -> HomeFragment()
    }

    override fun onDestroy() {
        activeAlarmDialog?.dismiss()
        activeAlarmDialog = null
        super.onDestroy()
    }

    private companion object {
        const val KEY_SELECTED_TAB_ID = "selected_tab_id"
        const val TAG_HOME = "tab_home"
        const val TAG_TASKS = "tab_tasks"
        const val TAG_SCHEDULE = "tab_schedule"
        const val TAG_TIMER = "tab_timer"
        val ALL_TAGS = listOf(TAG_HOME, TAG_TASKS, TAG_SCHEDULE, TAG_TIMER)
    }
}
