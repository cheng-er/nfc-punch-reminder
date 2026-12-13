package com.cheng.punchreminder.band

import com.cheng.punchreminder.data.Prefs
import org.json.JSONObject

object BandMessageHandler {
    fun handle(
        requestJson: String,
        gateway: BandArmGateway,
        prefs: Prefs,
        nowMillis: Long
    ): String {
        return runCatching {
            val request = JSONObject(requestJson)
            if (request.optInt("v", PROTOCOL_VERSION) != PROTOCOL_VERSION) {
                return invalidRequest().toString()
            }

            when (val action = request.optString("action")) {
                ACTION_ARM -> handleArm(gateway, nowMillis)
                ACTION_QUERY -> handleQuery(prefs)
                else -> invalidRequest(action.takeIf { it.isNotBlank() })
            }.toString()
        }.getOrElse {
            invalidRequest().toString()
        }
    }

    private fun handleArm(gateway: BandArmGateway, nowMillis: Long): JSONObject {
        return when (val result = gateway.arm(nowMillis)) {
            is ArmResult.Ok -> baseResponse(ok = true, action = ACTION_ARM)
                .put("armedUntil", result.armedUntilMillis)
            is ArmResult.Failed -> baseResponse(ok = false, action = ACTION_ARM)
                .put("msg", result.msg)
        }
    }

    private fun handleQuery(prefs: Prefs): JSONObject {
        val state = prefs.getState()
        return baseResponse(ok = true, action = ACTION_QUERY)
            .put("morning", state.morningPunched)
            .put("evening", state.eveningPunched)
            .put("otherCount", state.otherPunchTimes.size)
            .put("armedUntil", prefs.getWidgetCaptureArmedUntil())
    }

    private fun invalidRequest(action: String? = null): JSONObject {
        val response = JSONObject()
            .put("v", PROTOCOL_VERSION)
            .put("ok", false)
            .put("msg", "无效请求")
        if (action != null) {
            response.put("action", action)
        }
        return response
    }

    private fun baseResponse(ok: Boolean, action: String): JSONObject {
        return JSONObject()
            .put("v", PROTOCOL_VERSION)
            .put("ok", ok)
            .put("action", action)
    }

    private const val PROTOCOL_VERSION = 1
    private const val ACTION_ARM = "arm"
    private const val ACTION_QUERY = "query"
}
