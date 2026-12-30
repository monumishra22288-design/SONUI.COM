package com.aura.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent

class AuraAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var instance: AuraAccessibilityService? = null

        fun runCommand(command: String): String? {
            val needsAccessibility =
                command.startsWith("tap ") ||
                command.startsWith("click ") ||
                command.startsWith("scroll ") ||
                command == "go back" ||
                command == "press back" ||
                command == "go home" ||
                command == "home screen" ||
                command == "open notifications" ||
                command == "open quick settings"

            val service = instance

            if (service == null) {
                return if (needsAccessibility) {
                    "Please enable AURA Accessibility Service in Android settings."
                } else {
                    null
                }
            }

            return service.executeCommand(command)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // AURA only performs actions after a user command.
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    private fun executeCommand(command: String): String? {
        when {
            command == "go back" || command == "press back" -> {
                performGlobalAction(GLOBAL_ACTION_BACK)
                return "Going back."
            }

            command == "go home" || command == "home screen" -> {
                performGlobalAction(GLOBAL_ACTION_HOME)
                return "Going to home screen."
            }

            command == "open notifications" -> {
                performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                return "Opening notifications."
            }

            command == "open quick settings" -> {
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                return "Opening quick settings."
            }

            command == "scroll down" -> {
                return scrollScreen(true)
            }

            command == "scroll up" -> {
                return scrollScreen(false)
            }

            command.startsWith("tap ") ||
            command.startsWith("click ") -> {
                val target = command
                    .removePrefix("tap ")
                    .removePrefix("click ")
                    .trim()

                val root = rootInActiveWindow
                    ?: return "No active screen found."

                return if (tapText(root, target)) {
                    "Tapping $target."
                } else {
                    "I couldn't find $target on the screen."
                }
            }
        }

        return null
    }

    private fun scrollScreen(down: Boolean): String {
        val root = rootInActiveWindow
            ?: return "No active screen found."

        val action = if (down) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }

        return if (scrollNode(root, action)) {
            if (down) "Scrolling down." else "Scrolling up."
        } else {
            "I couldn't scroll this screen."
        }
    }

    private fun scrollNode(
        node: AccessibilityNodeInfo,
        action: Int
    ): Boolean {
        if (node.isScrollable && node.performAction(action)) {
            return true
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (scrollNode(child, action)) return true
        }

        return false
    }

    private fun tapText(
        node: AccessibilityNodeInfo,
        target: String
    ): Boolean {
        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()

        if (
            text.equals(target, ignoreCase = true) ||
            description.equals(target, ignoreCase = true)
        ) {
            if (node.isClickable &&
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            ) {
                return true
            }

            val parent = node.parent
            if (parent != null && parent.isClickable) {
                return parent.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK
                )
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (tapText(child, target)) return true
        }

        return false
    }
}
