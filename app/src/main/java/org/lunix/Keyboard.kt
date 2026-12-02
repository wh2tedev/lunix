package org.lunix

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private fun visible(view: View) =
    ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true

private fun setKeyboard(view: View, show: Boolean) {
    val activity = view.context.activity() ?: return
    view.requestFocus()
    val controller = WindowCompat.getInsetsController(activity.window, view)
    if (show) controller.show(WindowInsetsCompat.Type.ime()) else controller.hide(WindowInsetsCompat.Type.ime())
}

fun toggleKeyboard(view: View) = setKeyboard(view, !visible(view))
fun showKeyboard(view: View) { if (!visible(view)) setKeyboard(view, true) }
