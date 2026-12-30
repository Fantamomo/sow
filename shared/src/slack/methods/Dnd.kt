package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.SlackDndStatus
import com.fantamomo.sow.slack.model.UserId
import com.fantamomo.sow.slack.scope.SlackScopes

object Dnd {
    object Info : SlackMethod<Info.Params, SlackDndStatus>(
        name = "dnd.info",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.dnd.read,
        readOnly = true,
        params = ::Params,
        response = SlackDndStatus.serializer(),
    ) {
        class Params : SlackParams() {
            /** Leave out for the token's own user. */
            var user: UserId? by optional()
        }
    }
}