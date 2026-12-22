package com.nighthawkapps.lib.android.sdk.dao

import com.nighthawkapps.lib.uniffi.blackhawk.DrkDaoProposalDetail as FfiProposalDetail
import com.nighthawkapps.lib.uniffi.blackhawk.DrkDaoProposalSummary as FfiProposalSummary
import com.nighthawkapps.lib.uniffi.blackhawk.DrkDaoSummary as FfiDaoSummary
import com.nighthawkapps.lib.uniffi.blackhawk.DrkDaoTally as FfiTally

internal fun FfiDaoSummary.toSdk(): DarkfiDaoSummary =
    DarkfiDaoSummary(
        name = name,
        bullaB58 = bullaB58,
        govTokenId = govTokenId,
        quorumDisplay = quorumDisplay,
        proposerLimitDisplay = proposerLimitDisplay,
        approvalRatioPercent = approvalRatioPercent,
        mintHeight = mintHeight.takeIf { it >= 0 },
        canPropose = canPropose,
        canVote = canVote,
        canExec = canExec,
    )

internal fun FfiProposalSummary.toSdk(): DarkfiDaoProposalSummary =
    DarkfiDaoProposalSummary(
        proposalBullaB58 = proposalBullaB58,
        daoName = daoName,
        daoBullaB58 = daoBullaB58,
        authCallCount = authCallCount.toInt(),
        durationBlockwindows = durationBlockwindows.toLong(),
        creationBlockwindow = creationBlockwindow.toLong(),
        mintHeight = mintHeight.takeIf { it >= 0 },
        execHeight = execHeight.takeIf { it >= 0 },
        isExecuted = isExecuted,
        summaryLine = summaryLine,
        tally = tally?.toSdk(),
    )

internal fun FfiTally.toSdk(): DarkfiDaoTally =
    DarkfiDaoTally(
        yesDisplay = yesDisplay,
        noDisplay = noDisplay,
        quorumDisplay = quorumDisplay,
        missingDisplay = missingDisplay,
        yesPercent = yesPercent,
        neededPercent = neededPercent,
        turnoutPercent = turnoutPercent,
        passing = passing,
        passingEarly = passingEarly,
        ownVote = ownVote,
        ownVotePending = ownVotePending,
    )

internal fun FfiProposalDetail.toSdk(): DarkfiDaoProposalDetail {
    val summary =
        DarkfiDaoProposalSummary(
            proposalBullaB58 = proposalBullaB58,
            daoName = daoName,
            daoBullaB58 = daoBullaB58,
            authCallCount = authCallCount.toInt(),
            durationBlockwindows = durationBlockwindows.toLong(),
            creationBlockwindow = creationBlockwindow.toLong(),
            mintHeight = mintHeight.takeIf { it >= 0 },
            execHeight = execHeight.takeIf { it >= 0 },
            isExecuted = isExecuted,
            summaryLine = summaryLine,
            tally = tally?.toSdk(),
        )
    return DarkfiDaoProposalDetail(
        summary = summary,
        proposeTxHash = proposeTxHash,
        execTxHash = execTxHash,
        hasPlaintextData = hasPlaintextData,
    )
}
