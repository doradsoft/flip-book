package io.github.doradsoft.flipbook

import android.os.Build
import android.view.View
import android.view.ViewGroup

/** Preserve a page's own focus policy while it is parked next to the visible page. */
internal class PageFocus(private val view: View) {
    private val group = view as? ViewGroup
    private var saved: Policy? = null

    fun block() {
        if (saved != null) return
        saved = Policy(view, group)
        group?.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        view.isFocusable = false
    }

    fun restore() {
        val policy = saved ?: return
        saved = null
        policy.descendants?.let { group?.descendantFocusability = it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && policy.automatic) {
            view.setFocusable(View.FOCUSABLE_AUTO)
        } else {
            view.isFocusable = policy.focusable
        }
        if (policy.touchMode) view.isFocusableInTouchMode = true
    }

    private class Policy(view: View, group: ViewGroup?) {
        val descendants = group?.descendantFocusability
        val focusable = view.isFocusable
        val touchMode = view.isFocusableInTouchMode
        val automatic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && view.getFocusable() == View.FOCUSABLE_AUTO
    }
}
