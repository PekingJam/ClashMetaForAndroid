package com.github.kr328.clash.design

import android.content.Context
import android.view.View
import com.github.kr328.clash.design.adapter.HookLogAdapter
import com.github.kr328.clash.design.databinding.DesignHookLogBinding
import com.github.kr328.clash.design.util.applyFrom
import com.github.kr328.clash.design.util.applyLinearAdapter
import com.github.kr328.clash.design.util.bindAppBarElevation
import com.github.kr328.clash.design.util.layoutInflater
import com.github.kr328.clash.design.util.root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class HookLogDesign(context: Context) : Design<HookLogDesign.Request>(context) {
    enum class Request {
        Reload,
    }

    data class LogEntryView(
        val level: Int,
        val timestamp: Long,
        val source: String,
        val message: String,
        val stackTrace: String?,
    )

    private val binding = DesignHookLogBinding
        .inflate(context.layoutInflater, context.root, false)

    private val adapter = HookLogAdapter()

    override val root: View
        get() = binding.root

    suspend fun patchLogs(entries: List<LogEntryView>) {
        withContext(Dispatchers.Main) {
            adapter.entries = entries

            adapter.notifyDataSetChanged()
        }
    }

    init {
        binding.self = this

        binding.activityBarLayout.applyFrom(context)

        binding.mainList.recyclerList.also {
            it.bindAppBarElevation(binding.activityBarLayout)
            it.applyLinearAdapter(context, adapter)
        }
    }

    companion object {
        const val LEVEL_DEBUG = 0
        const val LEVEL_INFO = 1
        const val LEVEL_WARN = 2
        const val LEVEL_ERROR = 3
    }
}
