package com.dipash.app.feature.home

import com.dipash.app.core.model.Title
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/** The title that led the Daily Edition (the banner's first slide) on one calendar day ([day]: epoch day, local date). */
data class Lead(val day: Long, val id: String)

/**
 * The Daily Edition's lead: one title for the whole of a calendar day (the phone's local date), another the next day.
 * Leads of the last [REMEMBER] days are skipped while anything else can lead. Pure, so it is tested directly.
 */
object DailyLead {
    const val REMEMBER = 14

    /** The lead already chosen for [day], if any. */
    fun of(history: List<Lead>, day: Long): String? = history.lastOrNull { it.day == day }?.id

    /**
     * A new lead for [day]: the first title of the earliest of [tiers] that has one not led in the [REMEMBER] days
     * before. Titles in [exclude] (finished, tonight's film) or without wide art never lead. When every eligible title
     * (of [tiers] and [fallback]) led recently, the one led longest ago; null only when nothing at all is eligible.
     * Days after [day] (the clock or time zone went back) don't count, so a wrong clock can't hold a title back.
     */
    fun choose(tiers: List<List<Title>>, fallback: List<Title>, history: List<Lead>, day: Long, exclude: Set<String>): Title? {
        val lastLed = HashMap<String, Long>()
        history.filter { it.day in (day - REMEMBER) until day }.sortedBy { it.day }.forEach { lastLed[it.id] = it.day }
        fun ok(t: Title) = t.background != null && t.id !in exclude
        tiers.forEach { tier -> tier.firstOrNull { ok(it) && it.id !in lastLed }?.let { return it } }
        val all = (tiers.flatten() + fallback).filter(::ok).distinctBy { it.id }
        return all.firstOrNull { it.id !in lastLed } ?: all.minByOrNull { lastLed.getValue(it.id) }
    }

    /** [history] with [day]'s lead set to [id]; later days (a clock that went back) are dropped. Oldest first, kept short. */
    fun record(history: List<Lead>, day: Long, id: String): List<Lead> =
        (history.filter { it.day < day }.sortedBy { it.day } + Lead(day, id)).takeLast(REMEMBER + 6)

    /** [banner] with [lead] as its first slide (the others keep their order), at most [HeroPicker.COUNT] slides. */
    fun lead(banner: List<Title>, lead: Title): List<Title> =
        (listOf(lead) + banner.filter { it.id != lead.id }).take(HeroPicker.COUNT)
}

/**
 * The recent leads, kept on this device only (a few dozen bytes: dates and title ids). Null [file]: kept only while the
 * app runs. Blocking file access: call off the main thread.
 */
class DailyLeadStore(private val file: File?) {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var memory: List<Lead>? = null

    fun read(): List<Lead> = memory ?: runCatching {
        val f = file?.takeIf { it.isFile } ?: return@runCatching emptyList()
        (json.parseToJsonElement(f.readText()) as JsonObject)["leads"].let { it as? JsonArray }.orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val day = (o["day"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            Lead(day, id)
        }
    }.getOrDefault(emptyList()).also { memory = it }

    fun write(leads: List<Lead>) {
        memory = leads
        val f = file ?: return
        runCatching {
            val text = buildJsonObject {
                put("leads", buildJsonArray { leads.forEach { l -> add(buildJsonObject { put("day", l.day); put("id", l.id) }) } })
            }.toString()
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
        }
    }
}
