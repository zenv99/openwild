package org.openwild.app.ui

/** What the system Back gesture does on the current screen. */
enum class BackAction {
    /** Leave a sub-screen for the screen underneath it. */
    POP,
    /** Leave a non-Home tab (or the region picker shown with no pack) for Home. */
    HOME,
    /** Nothing left to go back to: let the system close the app. */
    EXIT,
}

object BackNav {
    /**
     * Back always stays inside the app unless the user is on Home with nothing open.
     * [regionPicker] is true while no pack is installed and Home shows the region picker.
     */
    fun action(stack: List<Screen>, regionPicker: Boolean = false): BackAction {
        val top = stack.lastOrNull() ?: Screen.Home
        if (stack.size > 1 && top !in TopLevel) return BackAction.POP
        if (top != Screen.Home) return BackAction.HOME
        if (regionPicker && stack.size > 1) return BackAction.POP
        return BackAction.EXIT
    }

    /** The stack after Back, or null when Back should close the app. */
    fun after(stack: List<Screen>, regionPicker: Boolean = false): List<Screen>? = when (action(stack, regionPicker)) {
        BackAction.POP -> stack.dropLast(1).ifEmpty { listOf(Screen.Home) }
        BackAction.HOME -> listOf(Screen.Home)
        BackAction.EXIT -> null
    }
}
