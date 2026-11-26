package com.aaryan.odiachat.skills

import org.json.JSONArray
import org.json.JSONObject

/**
 * Small helpers to write a skill's JSON Schema in readable Kotlin, e.g.
 *   schema(
 *     "seconds" to prop("integer", "Duration in seconds"),
 *     required = listOf("seconds"),
 *   )
 */
fun schema(vararg properties: Pair<String, JSONObject>, required: List<String> = emptyList()): JSONObject {
  val props = JSONObject()
  properties.forEach { (name, p) -> props.put(name, p) }
  return JSONObject()
    .put("type", "object")
    .put("properties", props)
    .put("required", JSONArray(required))
}

fun prop(type: String, description: String, enum: List<String>? = null): JSONObject =
  JSONObject().put("type", type).put("description", description).apply {
    if (enum != null) put("enum", JSONArray(enum))
  }
