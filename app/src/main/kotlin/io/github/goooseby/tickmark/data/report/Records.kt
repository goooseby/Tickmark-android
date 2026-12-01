package io.github.goooseby.tickmark.data.report

import io.github.goooseby.tickmark.data.*
import io.github.goooseby.tickmark.engine.analytics.DeviceReport
import io.github.goooseby.tickmark.engine.analytics.DeviceReportEngine
import io.github.goooseby.tickmark.engine.model.DeviceSpan
import io.github.goooseby.tickmark.engine.model.DeviceState
import java.time.LocalDate
import java.time.ZoneId


data class Records(
    val sessions: List<SessionRow> = emptyList(),
    val spans: List<SpanRow> = emptyList(),
    val annotations: List<AnnotationRow> = emptyList(),
    val apps: List<AppRow> = emptyList(),
    val coverage: List<CoverageRow> = emptyList(),
    val config: Map<String,String> = emptyMap(),
    val unlocks: List<Long> = emptyList(),
    val journal:List<JournalRow> = emptyList(),
    val summaries:List<SystemUsageSummary> = emptyList(),
) {
    /** Normalize once per immutable database snapshot, including conflicts in restored records. */
    val deviceSpans: List<DeviceSpan> by lazy {
        val source=spans.map { DeviceSpan(it.start,it.end,DeviceState.valueOf(it.state)) }
        val canonical = source.all { it.start < it.end } && (1 until source.size).all { index ->
            source[index - 1].end == source[index].start && source[index - 1].state != source[index].state
        }
        if (canonical) source else {
            val from = source.minOfOrNull { it.start } ?: 0
            val to = source.maxOfOrNull { it.end } ?: from
            DeviceReportEngine.project(source, from, to).spans
        }
    }

    fun deviceReport(from: Long, to: Long, now: Long = System.currentTimeMillis()): DeviceReport {
        val spans = deviceSpans
        val until = minOf(to, now)
        if (until <= from) return DeviceReportEngine.project(emptyList(), from, to, now)
        var first = spans.firstAfter(from) { it.end }
        val last = spans.firstAfter(until - 1) { it.start }
        // Retain the beginning of an away period crossing the report's left edge.
        if (first < last && spans[first].start <= from && spans[first].isAway()) {
            while (first > 0 && spans[first - 1].isAway()) first--
        }
        return DeviceReportEngine.project(spans.subList(first.coerceAtMost(last), last), from, to, now)
    }

    fun dayReport(date: LocalDate, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): DeviceReport =
        deviceReport(date.atStartOfDay(zone).toInstant().toEpochMilli(), date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now)

    private fun List<DeviceSpan>.firstAfter(time: Long, timestamp: (DeviceSpan) -> Long): Int {
        val index = binarySearch { timestamp(it).compareTo(time) }
        return if (index >= 0) index + 1 else -index - 1
    }

    private fun DeviceSpan.isAway() = state == DeviceState.SCREEN_OFF || state == DeviceState.LOCKED
}
