package com.fantamomo.sow.slack.engine

import com.fantamomo.sow.slack.method.SlackCallOptions
import com.fantamomo.sow.slack.method.SlackMethod

class SlackCall(
    val method: SlackMethod<*, *>,
    val params: Map<String, String>,
    val options: SlackCallOptions,
) {
    override fun toString(): String = "SlackCall(${method.name}, params=${params.keys})"
}