package app.dipash.pipstudio.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.dipash.pipstudio.model.BUILT_IN_CHARACTERS
import app.dipash.pipstudio.model.Brand
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

/** Projects and characters, stored as JSON files in the app's private storage. */
class Store(private val context: Context) {
    private val root = File(context.filesDir, "projects").apply { mkdirs() }
    private val charactersFile = File(context.filesDir, "characters.json")

    private val _projects = MutableStateFlow(loadAll())
    val projects: StateFlow<List<Project>> = _projects

    private val _characters = MutableStateFlow(loadCharacters())
    val characters: StateFlow<List<Character>> = _characters

    fun dir(id: String) = File(root, id).apply { mkdirs() }
    fun file(id: String, name: String) = File(dir(id), name)

    private fun loadAll(): List<Project> = (root.listFiles() ?: emptyArray())
        .mapNotNull { d -> File(d, "project.json").takeIf { it.exists() }?.let { runCatching { JSON.decodeFromString<Project>(it.readText()) }.getOrNull() } }
        .sortedByDescending { it.updatedAt }

    fun get(id: String): Project? = _projects.value.firstOrNull { it.id == id }

    @Synchronized
    fun save(p: Project, touch: Boolean = true): Project {
        val saved = if (touch) p.copy(updatedAt = System.currentTimeMillis()) else p
        val f = file(p.id, "project.json")
        val tmp = File(f.parentFile, "project.json.tmp")
        tmp.writeText(JSON.encodeToString(Project.serializer(), saved))
        tmp.renameTo(f)
        _projects.value = (_projects.value.filter { it.id != p.id } + saved).sortedByDescending { it.updatedAt }
        return saved
    }

    fun update(id: String, change: (Project) -> Project): Project? = synchronized(this) { get(id)?.let { save(change(it)) } }

    fun create(title: String): Project {
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val id = "$stamp-" + (1..6).map { "0123456789abcdef".random() }.joinToString("")
        return save(Project(id = id, title = title.ifBlank { "Untitled video" }))
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
        _projects.value = _projects.value.filter { it.id != id }
    }

    /** Copy the owner's audio into the project folder (the original is kept as it is). */
    fun importAudio(id: String, uri: Uri): Pair<String, String> {
        val name = displayName(uri) ?: "audio"
        val ext = name.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 } ?: "audio"
        val target = "voice.$ext"
        dir(id).listFiles()?.filter { it.name.startsWith("voice.") }?.forEach { it.delete() }
        context.contentResolver.openInputStream(uri)!!.use { input -> file(id, target).outputStream().use { input.copyTo(it) } }
        return target to name
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /* characters */

    private fun loadCharacters(): List<Character> {
        val custom = runCatching { JSON.decodeFromString<List<Character>>(charactersFile.readText()) }.getOrDefault(emptyList())
        val builtIns = BUILT_IN_CHARACTERS.map { b -> custom.firstOrNull { it.id == b.id }?.copy(builtIn = true) ?: b }
        return builtIns + custom.filter { c -> BUILT_IN_CHARACTERS.none { it.id == c.id } }
    }

    private fun writeCharacters(list: List<Character>) {
        // store only custom characters and edited built-ins
        val toStore = list.filter { c -> BUILT_IN_CHARACTERS.none { it == c } }
        charactersFile.writeText(JSON.encodeToString(kotlinx.serialization.builtins.ListSerializer(Character.serializer()), toStore))
        _characters.value = loadCharacters()
    }

    fun saveCharacter(c: Character) {
        val list = _characters.value.filter { it.id != c.id } + c
        writeCharacters(list)
    }

    /** Deletes a custom character, or resets a built-in one to how it shipped. */
    fun deleteCharacter(id: String) {
        val builtIn = BUILT_IN_CHARACTERS.firstOrNull { it.id == id }
        val list = _characters.value.filter { it.id != id } + listOfNotNull(builtIn)
        writeCharacters(list)
    }

    fun character(id: String): Character? = _characters.value.firstOrNull { it.id == id }

    /* channel branding */

    private val brandFile = File(context.filesDir, "brand.json")
    private val _brand = MutableStateFlow(runCatching { JSON.decodeFromString<Brand>(brandFile.readText()) }.getOrDefault(Brand()))
    val brand: StateFlow<Brand> = _brand
    fun saveBrand(b: Brand) { brandFile.writeText(JSON.encodeToString(Brand.serializer(), b)); _brand.value = b }

    /** Copy a picture the owner chose into the project; returns its path inside the project. */
    fun importPicture(id: String, uri: Uri): String {
        val name = "pictures/pic-${System.currentTimeMillis()}.jpg"
        val f = file(id, name).apply { parentFile?.mkdirs() }
        context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return name
    }
}
