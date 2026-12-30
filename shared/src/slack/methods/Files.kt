package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.FileId
import com.fantamomo.sow.slack.model.SlackFile
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Files {
    object Info : SlackMethod<Info.Params, Info.Response>(
        name = "files.info",
        tier = SlackTier.TIER_4,
        scopes = SlackScopes.files.read,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var file: FileId by required()
        }

        @Serializable
        class Response(val file: SlackFile)
    }
}