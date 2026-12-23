package com.wakenote.core.util

expect fun currentTimeMillis(): Long

expect fun randomUuid(): String

expect fun epochMsToIsoUtc(epochMs: Long): String

expect fun isoUtcToEpochMs(iso: String): Long?

expect fun formatShortTimestamp(epochMs: Long): String
