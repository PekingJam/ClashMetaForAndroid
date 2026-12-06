package com.github.kr328.clash

import com.github.kr328.clash.design.HookLogDesign
import com.github.kr328.clash.privilege.client.HookErrorClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

class HookLogActivity : BaseActivity<HookLogDesign>() {
    override suspend fun main() {
        val design = HookLogDesign(this)

        setContentDesign(design)

        design.requests.send(HookLogDesign.Request.Reload)

        while (isActive) {
            select<Unit> {
                events.onReceive {

                }
                design.requests.onReceive {
                    when (it) {
                        HookLogDesign.Request.Reload -> {
                            val result = withContext(Dispatchers.IO) {
                                HookErrorClient.query(this@HookLogActivity)
                            }

                            design.patchLogs(
                                result.logs.map { entry ->
                                    HookLogDesign.LogEntryView(
                                        entry.level,
                                        entry.timestamp,
                                        entry.source,
                                        entry.message,
                                        entry.stackTrace,
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
