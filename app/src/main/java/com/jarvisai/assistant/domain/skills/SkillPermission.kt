package com.jarvisai.assistant.domain.skills

/**
 * Closed permission vocabulary. A Skill can request only these, and the
 * installer rejects anything else. Nothing here grants access by itself:
 * every tool still goes through DeviceActionPolicy.
 */
enum class SkillPermission(val id: String, val description: String) {
    READ_NOTIFICATIONS("read_notifications", "Read notifications through the authorized listener"),
    LAUNCH_APPS("launch_apps", "Open installed applications"),
    DEVICE_SETTINGS("device_settings", "Open supported Android settings panels"),
    MEDIA_CONTROL("media_control", "Volume and media playback keys"),
    NOTES("notes", "Create notes"),
    REMINDERS("reminders", "Create alarms and reminders through supported intents"),
    SEND_MESSAGES_CONFIRMED("send_messages_confirmed", "Prepare SMS/WhatsApp drafts that always require confirmation"),
    CALL_CONFIRMED("call_confirmed", "Place calls only after explicit confirmation"),
    READ_MEMORY("read_memory", "Read user-approved memory facts"),
    WEB_RESEARCH("web_research", "Search the web when the user asks");

    companion object {
        fun fromId(id: String): SkillPermission? =
            values().firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
        fun ids(): Set<String> = values().map { it.id }.toSet()
    }
}

/**
 * Closed tool vocabulary mapped onto capabilities JARVIS already has.
 * The execution adapter (S9) translates these to AssistantIntent values;
 * no tool here bypasses confirmation.
 */
enum class SkillTool(val id: String, val permission: SkillPermission) {
    OPEN_APP("open_app", SkillPermission.LAUNCH_APPS),
    OPEN_YOUTUBE("open_youtube", SkillPermission.LAUNCH_APPS),
    SEARCH_YOUTUBE("search_youtube", SkillPermission.LAUNCH_APPS),
    OPEN_INSTAGRAM("open_instagram", SkillPermission.LAUNCH_APPS),
    OPEN_INSTAGRAM_REELS("open_instagram_reels", SkillPermission.LAUNCH_APPS),
    OPEN_WIFI_SETTINGS("open_wifi_settings", SkillPermission.DEVICE_SETTINGS),
    OPEN_BLUETOOTH_SETTINGS("open_bluetooth_settings", SkillPermission.DEVICE_SETTINGS),
    TAKE_SCREENSHOT("take_screenshot", SkillPermission.DEVICE_SETTINGS),
    FLASHLIGHT("flashlight", SkillPermission.DEVICE_SETTINGS),
    VOLUME("volume", SkillPermission.MEDIA_CONTROL),
    MEDIA_CONTROLS("media_controls", SkillPermission.MEDIA_CONTROL),
    SAVE_NOTE("save_note", SkillPermission.NOTES),
    SET_ALARM("set_alarm", SkillPermission.REMINDERS),
    READ_NOTIFICATIONS("read_notifications", SkillPermission.READ_NOTIFICATIONS),
    SEND_SMS_CONFIRMED("send_sms_confirmed", SkillPermission.SEND_MESSAGES_CONFIRMED),
    SEND_WHATSAPP_CONFIRMED("send_whatsapp_confirmed", SkillPermission.SEND_MESSAGES_CONFIRMED),
    CALL_CONFIRMED("call_confirmed", SkillPermission.CALL_CONFIRMED);

    companion object {
        fun fromId(id: String): SkillTool? =
            values().firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
        fun ids(): Set<String> = values().map { it.id }.toSet()
    }
}
