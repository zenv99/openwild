package org.openwild.app.ui

/** What the system Back gesture does on the current screen. */
enum class BackAction {
    /** Leave a sub-screen for the screen underneath it. */
    POP,
    /** Leave a non-Home tab for Home. */
    HOME,
    /** Nothing left to go back to: let the system close the app. */
    EXIT,
}

object BackNav {
    /** Back always stays inside the app unless the user is on Home with nothing open. */
    fun action(stack: List<Screen>): BackAction {
        val top = stack.lastOrNull() ?: Screen.Home
        if (stack.size > 1 && top !in TopLevel) return BackAction.POP
        if (top != Screen.Home) return BackAction.HOME
        return BackAction.EXIT
    }

    /** True while system Back has somewhere in the app to go, so it must not close the app. */
    fun canGoBack(stack: List<Screen>): Boolean = action(stack) != BackAction.EXIT

    /** The stack after Back, or null when Back should close the app. */
    fun after(stack: List<Screen>): List<Screen>? = when (action(stack)) {
        BackAction.POP -> stack.dropLast(1).ifEmpty { listOf(Screen.Home) }
        BackAction.HOME -> listOf(Screen.Home)
        BackAction.EXIT -> null
    }
}
