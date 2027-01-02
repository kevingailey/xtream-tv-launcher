package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.XtreamAccount
import com.xtreamtv.launcher.data.model.XtreamAccountInfo
import com.xtreamtv.launcher.data.model.XtreamCatalogPayload

/**
 * Pure merger combining multiple Xtream account catalogs into one unified guide, VOD, and
 * Series catalog while keeping primary account IDs unprefixed and scoping secondary account
 * IDs to prevent Compose key, EPG cache, and favorite collisions.
 */
object XtreamCatalogMerger {

    const val SEP = "::"

    data class AccountCatalogSlice(
        val account: XtreamAccount,
        val payload: XtreamCatalogPayload
    )

    fun isPrimaryAccountId(accountId: String): Boolean =
        accountId.isBlank() || accountId == XtreamAccountStore.PRIMARY_ACCOUNT_ID

    fun scopedId(accountId: String, rawId: String): String =
        if (isPrimaryAccountId(accountId)) rawId else "$accountId$SEP$rawId"

    fun accountIdFromScoped(id: String): String =
        if (id.contains(SEP)) id.substringBefore(SEP) else ""

    fun merge(slices: List<AccountCatalogSlice>): XtreamCatalogPayload {
        if (slices.isEmpty()) {
            return XtreamCatalogPayload(
                accountInfo = XtreamAccountInfo(),
                liveCategories = emptyList(),
                liveChannels = emptyList(),
                vodCategories = emptyList(),
                vodMovies = emptyList(),
                seriesCategories = emptyList(),
                vodSeries = emptyList()
            )
        }

        val liveCategories = mutableListOf<MediaCategory>()
        val liveCatByNormName = LinkedHashMap<String, String>()
        val liveChannels = mutableListOf<LiveChannel>()
        val seenLiveIds = HashSet<String>()

        val vodCategories = mutableListOf<MediaCategory>()
        val vodCatByNormName = LinkedHashMap<String, String>()
        val vodMovies = mutableListOf<VodMovie>()
        val seenVodIds = HashSet<String>()

        val seriesCategories = mutableListOf<MediaCategory>()
        val seriesCatByNormName = LinkedHashMap<String, String>()
        val vodSeries = mutableListOf<VodSeries>()
        val seenSeriesIds = HashSet<String>()

        var primaryInfo: XtreamAccountInfo? = null
        var firstInfo: XtreamAccountInfo? = null

        for (slice in slices) {
            val acct = slice.account
            val acctId = acct.id
            val acctLabel = acct.displayLabel
            val p = slice.payload

            if (firstInfo == null) firstInfo = p.accountInfo
            if (acct.isPrimary || isPrimaryAccountId(acctId)) primaryInfo = p.accountInfo

            val liveCatRemap = mergeCategories(
                source = p.liveCategories,
                acctId = acctId,
                acctLabel = acctLabel,
                merged = liveCategories,
                canonicalByNormName = liveCatByNormName
            )
            for (ch in p.liveChannels) {
                val rawId = ch.providerStreamId
                val finalId = scopedId(acctId, rawId)
                if (!seenLiveIds.add(finalId)) continue
                val mappedCat = liveCatRemap[ch.categoryId] ?: scopedId(acctId, ch.categoryId)
                liveChannels.add(
                    ch.copy(
                        streamId = finalId,
                        categoryId = mappedCat,
                        accountId = acctId,
                        accountLabel = acctLabel,
                        rawStreamId = rawId
                    )
                )
            }

            val vodCatRemap = mergeCategories(
                source = p.vodCategories,
                acctId = acctId,
                acctLabel = acctLabel,
                merged = vodCategories,
                canonicalByNormName = vodCatByNormName
            )
            for (movie in p.vodMovies) {
                val rawId = movie.providerStreamId
                val finalId = scopedId(acctId, rawId)
                if (!seenVodIds.add(finalId)) continue
                val mappedCat = vodCatRemap[movie.categoryId] ?: scopedId(acctId, movie.categoryId)
                vodMovies.add(
                    movie.copy(
                        streamId = finalId,
                        categoryId = mappedCat,
                        accountId = acctId,
                        accountLabel = acctLabel,
                        rawStreamId = rawId
                    )
                )
            }

            val seriesCatRemap = mergeCategories(
                source = p.seriesCategories,
                acctId = acctId,
                acctLabel = acctLabel,
                merged = seriesCategories,
                canonicalByNormName = seriesCatByNormName
            )
            for (series in p.vodSeries) {
                val rawId = series.providerSeriesId
                val finalId = scopedId(acctId, rawId)
                if (!seenSeriesIds.add(finalId)) continue
                val mappedCat = seriesCatRemap[series.categoryId] ?: scopedId(acctId, series.categoryId)
                vodSeries.add(
                    series.copy(
                        seriesId = finalId,
                        categoryId = mappedCat,
                        accountId = acctId,
                        accountLabel = acctLabel,
                        rawSeriesId = rawId
                    )
                )
            }
        }

        return XtreamCatalogPayload(
            accountInfo = primaryInfo ?: firstInfo ?: XtreamAccountInfo(),
            liveCategories = liveCategories,
            liveChannels = liveChannels,
            vodCategories = vodCategories,
            vodMovies = vodMovies,
            seriesCategories = seriesCategories,
            vodSeries = vodSeries
        )
    }

    private fun mergeCategories(
        source: List<MediaCategory>,
        acctId: String,
        acctLabel: String,
        merged: MutableList<MediaCategory>,
        canonicalByNormName: MutableMap<String, String>
    ): Map<String, String> {
        val remap = HashMap<String, String>(source.size)
        for (cat in source) {
            val normName = cat.name.trim().lowercase()
            val existingCanonical = if (normName.isNotEmpty()) canonicalByNormName[normName] else null
            if (existingCanonical != null) {
                remap[cat.id] = existingCanonical
            } else {
                val newId = scopedId(acctId, cat.id)
                if (normName.isNotEmpty()) canonicalByNormName[normName] = newId
                remap[cat.id] = newId
                merged.add(
                    cat.copy(
                        id = newId,
                        accountId = acctId,
                        accountLabel = acctLabel
                    )
                )
            }
        }
        return remap
    }
}
