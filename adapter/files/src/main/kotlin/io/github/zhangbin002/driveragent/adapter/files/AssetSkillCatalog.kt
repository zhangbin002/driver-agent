package io.github.zhangbin002.driveragent.adapter.files

import android.content.res.AssetManager
import io.github.zhangbin002.driveragent.ports.skill.SkillCatalog
import io.github.zhangbin002.driveragent.ports.skill.ToolArgumentsReader
import io.github.zhangbin002.driveragent.protocol.skill.SkillCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AssetSkillCatalog(private val assets: AssetManager) : SkillCatalog {
    override suspend fun load() = withContext(Dispatchers.IO) {
        assets.list("skills").orEmpty().sorted().map { directory ->
            val base = "skills/$directory"
            SkillCodec.decode(read("$base/SKILL.md"), read("$base/actions.json"))
        }
    }

    private fun read(path: String): String = assets.open(path).bufferedReader().use { it.readText() }
}

object JsonToolArgumentsReader : ToolArgumentsReader {
    override fun read(json: String): Map<String, String> = SkillCodec.readArguments(json)
}
