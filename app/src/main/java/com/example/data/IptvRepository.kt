    // ==================== IMDB PARENTS GUIDE ENGINE ====================

    private fun extractCleanTitleAndYear(rawTitle: String, fallbackYear: String? = null): Pair<String, String?> {
        val yearRegex = Regex("""[\[\(\-–—]?\s*(19\d{2}|20\d{2})\s*[\]\)]?""")
        val extractedYear = fallbackYear?.take(4)?.takeIf { it.length == 4 }
            ?: yearRegex.find(rawTitle)?.groupValues?.getOrNull(1)

        var cleaned = rawTitle
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(Regex("""\((?:19|20)\d{2}\)"""), " ")
            .replace(Regex("""[\-–—]\s*(?:19|20)\d{2}\b"""), " ")
            .replace(Regex("""\b(?:4K|UHD|FHD|HD|SD|1080p|720p|2160p|HEVC|H265|H264|Multi-Sub|Dubbed|Subbed|Arabic|English)\b""", RegexOption.IGNORE_CASE), " ")
            .replace("&", " and ")
            .replace(Regex("""[^\p{L}\p{N}\s':]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (cleaned.isBlank()) cleaned = rawTitle.trim()
        return cleaned to extractedYear
    }

    private fun mapSeverityText(raw: String?): ParentsGuideSeverity {
        val upper = raw?.uppercase(Locale.US)?.trim().orEmpty()
        return when {
            upper.contains("SEVERE") -> ParentsGuideSeverity.SEVERE
            upper.contains("MODERATE") -> ParentsGuideSeverity.MODERATE
            upper.contains("MILD") -> ParentsGuideSeverity.MILD
            upper.contains("NONE") -> ParentsGuideSeverity.NONE
            else -> ParentsGuideSeverity.UNKNOWN
        }
    }

    private fun parseParentsGuideFromNextData(
        html: String,
        fallbackCert: String?
    ): ParentsGuideInfo? {
        val scriptMarker = """id="__NEXT_DATA__""""
        val markerIdx = html.indexOf(scriptMarker)
        if (markerIdx == -1) return null

        val jsonStart = html.indexOf('>', markerIdx) + 1
        val jsonEnd = html.indexOf("</script>", jsonStart)
        if (jsonStart <= 0 || jsonEnd <= jsonStart) return null

        val jsonStr = html.substring(jsonStart, jsonEnd)
        val root = JSONObject(jsonStr)

        var sex = ParentsGuideSeverity.UNKNOWN
        var violence = ParentsGuideSeverity.UNKNOWN
        var profanity = ParentsGuideSeverity.UNKNOWN
        var alcohol = ParentsGuideSeverity.UNKNOWN
        var frightening = ParentsGuideSeverity.UNKNOWN
        var detectedCert = fallbackCert?.takeIf { it.isNotBlank() }

        fun scanJsonNode(node: Any?) {
            when (node) {
                is JSONObject -> {
                    if (detectedCert.isNullOrBlank() && node.has("certificate")) {
                        val certObj = node.optJSONObject("certificate")
                        val r = certObj?.optString("rating", "")?.takeIf { it.isNotBlank() && it != "null" }
                        if (!r.isNullOrBlank()) detectedCert = r
                    }

                    if (node.has("category") && node.has("severity")) {
                        val catObj = node.optJSONObject("category")
                        val sevObj = node.optJSONObject("severity")
                        val catKey = "${catObj?.optString("id", "")} ${catObj?.optString("text", "")}".uppercase(Locale.US)
                        val sevVal = sevObj?.optString("id", "").orEmpty().ifBlank { sevObj?.optString("text", "").orEmpty() }
                        val mapped = mapSeverityText(sevVal)

                        if (mapped != ParentsGuideSeverity.UNKNOWN) {
                            when {
                                catKey.contains("NUDITY") || catKey.contains("SEX") -> sex = mapped
                                catKey.contains("VIOLENCE") -> violence = mapped
                                catKey.contains("PROFANITY") -> profanity = mapped
                                catKey.contains("ALCOHOL") || catKey.contains("DRUG") -> alcohol = mapped
                                catKey.contains("FRIGHTENING") || catKey.contains("INTENSE") -> frightening = mapped
                            }
                        }
                    }

                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        scanJsonNode(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        scanJsonNode(node.opt(i))
                    }
                }
            }
        }

        scanJsonNode(root)

        val info = ParentsGuideInfo(
            ageRating = detectedCert,
            sexAndNudity = sex,
            violenceAndGore = violence,
            profanity = profanity,
            alcoholDrugsSmoking = alcohol,
            frighteningScenes = frightening
        )
        return info.takeIf { it.hasAnyData() }
    }

    private suspend fun fetchImdbParentsGuide(
        rawTitle: String,
        releaseDate: String? = null,
        serverAgeRating: String? = null,
        isSeries: Boolean = false
    ): ParentsGuideInfo = withContext(Dispatchers.IO) {
        val (cleanTitle, year) = extractCleanTitleAndYear(rawTitle, releaseDate)
        val cacheKey = "v5_${cleanTitle.lowercase(Locale.US)}|${year.orEmpty()}|$isSeries"

        parentsGuideCache[cacheKey]?.let { cached ->
            return@withContext if (!serverAgeRating.isNullOrBlank() && cached.ageRating.isNullOrBlank()) {
                cached.copy(ageRating = serverAgeRating)
            } else {
                cached
            }
        }

        val savedJson = prefs.getString("pg_cache_$cacheKey", null)
        if (!savedJson.isNullOrBlank()) {
            try {
                val obj = JSONObject(savedJson)
                val info = ParentsGuideInfo(
                    ageRating = obj.optString("age", "").ifBlank { serverAgeRating },
                    sexAndNudity = ParentsGuideSeverity.valueOf(obj.optString("sex", "UNKNOWN")),
                    violenceAndGore = ParentsGuideSeverity.valueOf(obj.optString("violence", "UNKNOWN")),
                    profanity = ParentsGuideSeverity.valueOf(obj.optString("profanity", "UNKNOWN")),
                    alcoholDrugsSmoking = ParentsGuideSeverity.valueOf(obj.optString("alcohol", "UNKNOWN")),
                    frighteningScenes = ParentsGuideSeverity.valueOf(obj.optString("frightening", "UNKNOWN"))
                )
                if (info.hasAnyData()) {
                    parentsGuideCache[cacheKey] = info
                    return@withContext info
                }
            } catch (_: Exception) {}
        }

        try {
            val queriesToTry = buildList {
                if (!year.isNullOrBlank()) add("$cleanTitle $year")
                add(cleanTitle)
            }.distinct()

            var imdbId: String? = null
            for (q in queriesToTry) {
                val encodedQuery = URLEncoder.encode(q, "UTF-8").replace("+", "%20")
                val firstChar = q.firstOrNull { it.isLetterOrDigit() }?.lowercaseChar() ?: 'a'
                val suggestUrl = "https://v3.sg.media-imdb.com/suggestion/$firstChar/$encodedQuery.json"

                val suggestReq = Request.Builder()
                    .url(suggestUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                    .header("Accept", "application/json")
                    .build()

                metadataHttpClient.newCall(suggestReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val arr = JSONObject(body).optJSONArray("d")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val item = arr.optJSONObject(i) ?: continue
                                val id = item.optString("id", "")
                                if (!id.startsWith("tt")) continue
                                val qid = item.optString("qid", "")
                                val itemYear = item.optInt("y", 0).toString()

                                val typeMatches = if (isSeries) {
                                    qid.contains("tvSeries", true) || qid.contains("tvMiniSeries", true) || qid.isBlank()
                                } else {
                                    qid.contains("movie", true) || qid.contains("tvMovie", true) || qid.isBlank()
                                }
                                if (typeMatches && (year == null || itemYear == year || imdbId == null)) {
                                    imdbId = id
                                    if (year == null || itemYear == year) break
                                }
                            }
                        }
                    }
                }
                if (!imdbId.isNullOrBlank()) break
            }

            if (imdbId.isNullOrBlank()) {
                return@withContext ParentsGuideInfo(ageRating = serverAgeRating?.takeIf { it.isNotBlank() })
            }

            val pageUrls = listOf(
                "https://m.imdb.com/title/$imdbId/parentalguide",
                "https://www.imdb.com/title/$imdbId/parentalguide"
            )

            for (url in pageUrls) {
                val pageReq = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()

                metadataHttpClient.newCall(pageReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        val parsed = parseParentsGuideFromNextData(html, serverAgeRating)
                        if (parsed != null && parsed.hasAnyData()) {
                            parentsGuideCache[cacheKey] = parsed
                            val jsonCache = JSONObject().apply {
                                put("age", parsed.ageRating ?: "")
                                put("sex", parsed.sexAndNudity.name)
                                put("violence", parsed.violenceAndGore.name)
                                put("profanity", parsed.profanity.name)
                                put("alcohol", parsed.alcoholDrugsSmoking.name)
                                put("frightening", parsed.frighteningScenes.name)
                            }.toString()
                            prefs.edit().putString("pg_cache_$cacheKey", jsonCache).apply()
                            return@withContext parsed
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        ParentsGuideInfo(ageRating = serverAgeRating?.takeIf { it.isNotBlank() })
    }

    // ==================== END IMDB PARENTS GUIDE ENGINE ====================
