package com.example.voicevox

object CuraConstants {
    // SharedPreferences Names
    const val PREFS_APP = "AppPrefs"
    const val PREFS_PLAYER = "PlayerPrefs"
    const val PREFS_CHARACTER = "CharacterPrefs"
    const val PREFS_ALARM = "AlarmPrefs"
    const val PREFS_TODO = "TodoPrefs"
    const val PREFS_SCHEDULE = "SchedulePrefs"
    const val PREFS_TIMETABLE = "TimetablePrefs"
    const val PREFS_ATTENDANCE = "AttendancePrefs"

    // Common Keys
    const val KEY_TOTAL_EXP = "totalExp"
    const val KEY_COMPLETED_TASK_COUNT = "completed_task_count"
    const val KEY_ALARM_WAKEUP_COUNT = "alarm_wakeup_count"
    
    const val KEY_PENDING_EXP = "pending_exp"
    
    // Praise Flags
    const val KEY_PENDING_TASK_PRAISE = "pending_task_praise"
    const val KEY_PENDING_ALARM_PRAISE = "pending_alarm_praise"
    
    // Usability / View Preferences
    const val KEY_DEFAULT_TIMETABLE_VIEW = "default_timetable_view"
    const val VIEW_MODE_MONTH = "MONTH"
    const val VIEW_MODE_WEEK = "WEEK"
    const val VIEW_MODE_DAY = "DAY"
    const val KEY_SKIPPED_UPDATE_VERSION = "skipped_update_version"

    // Alarm Keys
    const val KEY_ALARM_LIST = "alarmListJSON"
    const val KEY_ALARM_DISMISS_QR = "alarm_dismiss_qr"
    const val DEFAULT_ALARM_DISMISS_QR = "CURA_DISMISS_ALARM"
    
    // Todo Keys
    const val KEY_TASK_LIST = "taskListJSON"
    
    // Schedule Keys
    const val KEY_EVENT_LIST = "eventListJSON"
    const val KEY_EVENT_LIST_BACKUP = "eventListJSON_backup"
    
    // Timetable Keys
    const val KEY_ICS_CACHE = "icsCacheJSON"
    
    // Character Keys
    const val KEY_MEMORY_UNLOCKED = "memory_unlocked"
    const val KEY_CUMULATIVE_INTERACTION = "cumulativeInteractionCount"

    // Ecosystem Broadcast Actions
    const val ACTION_ALARM_STARTED = "jp.cura.action.ALARM_STARTED"
    const val ACTION_ALARM_DISMISSED = "jp.cura.action.ALARM_DISMISSED"
}
