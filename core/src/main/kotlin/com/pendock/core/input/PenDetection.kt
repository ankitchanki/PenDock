package com.pendock.core.input

enum class InputTier { T2, T3 }
enum class ProbeTrial { HOVER, CONTACT, AWAY }

object PenDetection {
    const val RECEIVER = "com.pendock.service.input.PenDetectionReceiver"
    const val STATUS = "com.pendock.detection.STATUS"
    const val START = "com.pendock.detection.START"
    const val ARM = "com.pendock.detection.ARM"
    const val FINISH = "com.pendock.detection.FINISH"
    const val CANCEL = "com.pendock.detection.CANCEL"
    const val TRIAL = "trial"
    const val TIER = "tier"
    const val SESSION = "session"
    const val OWNER = "owner"
    const val KEYCODE = "keycode"
    const val SOURCES = "sources"
    const val MATCHED_TRIALS = "matchedTrials"
}
