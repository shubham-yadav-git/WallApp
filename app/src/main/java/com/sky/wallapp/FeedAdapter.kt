package com.sky.wallapp

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.Glide
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** One row of a masonry screen. Pins, ads and collection cards take one column; the rest span. */
sealed class FeedRow(val id: String) {
    data class Heading(val title: String, val count: String?) : FeedRow("heading")
    data class SizeFilterBar(val filters: SizeFilters.Filters) : FeedRow("size-filters")
    data class Daily(val image: Wallpaper) : FeedRow("daily")
    data class InterestPicker(val categories: List<WallpaperRepository.CategoryInfo>, val selected: Set<String>) :
        FeedRow("interests")
    data class Recent(val items: List<Wallpaper>, val showSeeAll: Boolean) : FeedRow("recent")
    data class Empty(
        val title: String?,
        val message: String,
        val action: String?,
        val actionId: Int,
        val iconRes: Int = 0
    ) : FeedRow("empty")
    data object Loading : FeedRow("loading")
    data class SyncBanner(val account: SavedSync.Account) : FeedRow("sync")
    data class SavedTabs(val selected: SavedTab, val favorites: Int, val collections: Int, val recent: Int) : FeedRow("tabs")
    data class SubAction(val label: String, val actionId: Int) : FeedRow("sub")
    data class Pin(val image: Wallpaper, val index: Int, val saved: Boolean) : FeedRow("pin:${image.key}")
    data class Ad(val slot: Int, val ad: NativeAd) : FeedRow("ad:$slot")
    data class CollectionCard(val collection: SavedStore.Collection, val covers: List<Wallpaper>) :
        FeedRow("collection:${collection.id}")
}

enum class SavedTab { FAVORITES, COLLECTIONS, RECENT }

/** Callbacks from feed rows; screens override what they use. */
interface FeedListener {
    fun onPinClick(row: FeedRow.Pin) {}
    fun onPinLongClick(row: FeedRow.Pin) {}
    fun onDailyClick(image: Wallpaper) {}
    fun onInterestsDone(selected: Set<String>) {}
    fun onInterestsSkip() {}
    fun onRecentClick(items: List<Wallpaper>, index: Int) {}
    fun onRecentSeeAll() {}
    fun onRecentClear() {}
    fun onEmptyAction(actionId: Int) {}
    fun onSubAction(actionId: Int) {}
    fun onSignIn() {}
    fun onSavedTab(tab: SavedTab) {}
    fun onCollectionClick(collection: SavedStore.Collection) {}
    fun onSizeFilters(filters: SizeFilters.Filters) {}
}

class FeedAdapter(private val listener: FeedListener) : ListAdapter<FeedRow, RecyclerView.ViewHolder>(DIFF) {

    /** Long-pressing a pin calls [FeedListener.onPinLongClick] only when enabled. */
    var longPressEnabled = true

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is FeedRow.Heading -> TYPE_HEADING
        is FeedRow.SizeFilterBar -> TYPE_SIZE_FILTERS
        is FeedRow.Daily -> TYPE_DAILY
        is FeedRow.InterestPicker -> TYPE_INTERESTS
        is FeedRow.Recent -> TYPE_RECENT
        is FeedRow.Empty -> TYPE_EMPTY
        FeedRow.Loading -> TYPE_LOADING
        is FeedRow.SyncBanner -> TYPE_SYNC
        is FeedRow.SavedTabs -> TYPE_TABS
        is FeedRow.SubAction -> TYPE_SUB
        is FeedRow.Pin -> TYPE_PIN
        is FeedRow.Ad -> TYPE_AD
        is FeedRow.CollectionCard -> TYPE_COLLECTION
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        fun inflate(layout: Int) = inflater.inflate(layout, parent, false)
        val holder = when (viewType) {
            TYPE_PIN -> ViewHolder.inflate(parent)
            TYPE_AD -> FeedAds.PinHolder.inflate(parent)
            TYPE_COLLECTION -> CollectionHolder(inflate(R.layout.item_collection_card))
            TYPE_HEADING -> HeadingHolder(inflate(R.layout.item_feed_heading))
            TYPE_SIZE_FILTERS -> SizeFiltersHolder(inflate(R.layout.item_size_filters))
            TYPE_DAILY -> DailyHolder(inflate(R.layout.item_daily_hero))
            TYPE_INTERESTS -> InterestsHolder(inflate(R.layout.item_interests))
            TYPE_RECENT -> RecentHolder(inflate(R.layout.item_recent_strip))
            TYPE_EMPTY -> EmptyHolder(inflate(R.layout.item_feed_empty))
            TYPE_SYNC -> SyncHolder(inflate(R.layout.item_sync_banner))
            TYPE_TABS -> TabsHolder(inflate(R.layout.item_saved_tabs))
            TYPE_SUB -> SubActionHolder(inflate(R.layout.item_sub_action))
            else -> LoadingHolder(inflate(R.layout.item_feed_loading))
        }
        val spansOneColumn = viewType == TYPE_PIN || viewType == TYPE_AD || viewType == TYPE_COLLECTION
        holder.itemView.layoutParams = StaggeredGridLayoutManager.LayoutParams(holder.itemView.layoutParams).apply {
            isFullSpan = !spansOneColumn
        }
        return holder
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is FeedRow.Pin -> (holder as ViewHolder).bind(
                row.image,
                row.saved,
                onClick = { listener.onPinClick(row) },
                onLongClick = if (longPressEnabled) ({ listener.onPinLongClick(row) }) else null
            )
            is FeedRow.Ad -> (holder as FeedAds.PinHolder).bind(row.ad)
            is FeedRow.CollectionCard -> (holder as CollectionHolder).bind(row)
            is FeedRow.Heading -> (holder as HeadingHolder).bind(row)
            is FeedRow.SizeFilterBar -> (holder as SizeFiltersHolder).bind(row)
            is FeedRow.Daily -> (holder as DailyHolder).bind(row)
            is FeedRow.InterestPicker -> (holder as InterestsHolder).bind(row)
            is FeedRow.Recent -> (holder as RecentHolder).bind(row)
            is FeedRow.Empty -> (holder as EmptyHolder).bind(row)
            is FeedRow.SyncBanner -> (holder as SyncHolder).bind(row)
            is FeedRow.SavedTabs -> (holder as TabsHolder).bind(row)
            is FeedRow.SubAction -> (holder as SubActionHolder).bind(row)
            FeedRow.Loading -> Unit
        }
    }

    override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
        (holder as? LoadingHolder)?.startPulse()
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        (holder as? LoadingHolder)?.stopPulse()
    }

    // ── Holders ─────────────────────────────────────────────────────────────────

    /** Skeleton masonry: one column of placeholder tiles per grid span, pulsing while attached. */
    private class LoadingHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val pulse = ObjectAnimator.ofFloat(view, View.ALPHA, 1f, 0.45f).apply {
            duration = 750
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        }

        init {
            val columns = view as LinearLayout
            val context = view.context
            val density = context.resources.displayMetrics.density
            val gutter = context.resources.getDimensionPixelSize(R.dimen.pin_gutter)
            repeat(spanCount(context)) { column ->
                val tiles = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                repeat(SKELETON_ROWS) { row ->
                    val height = SKELETON_HEIGHTS_DP[(column + row * 2) % SKELETON_HEIGHTS_DP.size]
                    tiles.addView(View(context).apply {
                        setBackgroundResource(R.drawable.skeleton_tile)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (height * density).toInt()).apply {
                        setMargins(gutter, gutter, gutter, gutter)
                    })
                }
                columns.addView(tiles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
        }

        fun startPulse() {
            // Stay still when the user turned animations off (API 26+ can tell)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()) pulse.start()
        }

        fun stopPulse() {
            pulse.cancel()
            itemView.alpha = 1f
        }
    }

    private class HeadingHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.heading_title)
        private val count: TextView = view.findViewById(R.id.heading_count)
        fun bind(row: FeedRow.Heading) {
            title.text = row.title
            count.text = row.count
            count.isVisible = row.count != null
        }
    }

    private inner class SizeFiltersHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val fits = mapOf(
            SizeFilters.Fit.ALL to view.findViewById<TextView>(R.id.fit_all),
            SizeFilters.Fit.PHONE to view.findViewById(R.id.fit_phone),
            SizeFilters.Fit.DESKTOP to view.findViewById(R.id.fit_desktop)
        )
        private val uhd: TextView = view.findViewById(R.id.toggle_4k)

        fun bind(row: FeedRow.SizeFilterBar) {
            val filters = row.filters
            fits.forEach { (fit, button) ->
                button.isSelected = fit == filters.fit
                button.setOnClickListener { if (fit != filters.fit) listener.onSizeFilters(filters.copy(fit = fit)) }
            }
            uhd.isSelected = filters.uhd
            uhd.setOnClickListener { listener.onSizeFilters(filters.copy(uhd = !filters.uhd)) }
        }
    }

    private inner class EmptyHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.empty_icon)
        private val title: TextView = view.findViewById(R.id.empty_title)
        private val message: TextView = view.findViewById(R.id.empty_message)
        private val action: MaterialButton = view.findViewById(R.id.empty_action)
        fun bind(row: FeedRow.Empty) {
            icon.isVisible = row.iconRes != 0
            if (row.iconRes != 0) icon.setImageResource(row.iconRes)
            title.text = row.title
            title.isVisible = row.title != null
            message.text = row.message
            action.text = row.action
            action.isVisible = row.action != null
            action.setOnClickListener { listener.onEmptyAction(row.actionId) }
        }
    }

    private inner class SubActionHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val button: MaterialButton = view.findViewById(R.id.sub_action)
        fun bind(row: FeedRow.SubAction) {
            button.text = row.label
            button.setOnClickListener { listener.onSubAction(row.actionId) }
        }
    }

    private inner class SyncHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val signedOut: View = view.findViewById(R.id.banner_signed_out)
        private val note: TextView = view.findViewById(R.id.banner_note)
        init {
            view.findViewById<View>(R.id.banner_google).setOnClickListener { listener.onSignIn() }
        }
        fun bind(row: FeedRow.SyncBanner) {
            val user = row.account.user
            signedOut.isVisible = row.account.known && user == null
            note.isVisible = user != null
            if (user != null) {
                note.text = syncText(note.context, row.account.status, user.email)
            }
        }
    }

    private inner class TabsHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val group: ChipGroup = view.findViewById(R.id.saved_tabs)
        private val favorites: Chip = view.findViewById(R.id.tab_favorites)
        private val collections: Chip = view.findViewById(R.id.tab_collections)
        private val recent: Chip = view.findViewById(R.id.tab_recent)
        private var binding = false
        init {
            group.setOnCheckedStateChangeListener { _, ids ->
                if (binding) return@setOnCheckedStateChangeListener
                when (ids.firstOrNull()) {
                    R.id.tab_favorites -> listener.onSavedTab(SavedTab.FAVORITES)
                    R.id.tab_collections -> listener.onSavedTab(SavedTab.COLLECTIONS)
                    R.id.tab_recent -> listener.onSavedTab(SavedTab.RECENT)
                }
            }
        }
        fun bind(row: FeedRow.SavedTabs) {
            val context = itemView.context
            fun label(res: Int, count: Int) = context.getString(res) + if (count > 0) "  $count" else ""
            binding = true
            favorites.text = label(R.string.tab_favourites, row.favorites)
            collections.text = label(R.string.tab_collections, row.collections)
            recent.text = label(R.string.tab_recent, row.recent)
            group.check(
                when (row.selected) {
                    SavedTab.FAVORITES -> R.id.tab_favorites
                    SavedTab.COLLECTIONS -> R.id.tab_collections
                    SavedTab.RECENT -> R.id.tab_recent
                }
            )
            binding = false
        }
    }

    private inner class CollectionHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val covers = listOf<ImageView>(
            view.findViewById(R.id.cover_0), view.findViewById(R.id.cover_1), view.findViewById(R.id.cover_2)
        )
        private val name: TextView = view.findViewById(R.id.collection_name)
        private val count: TextView = view.findViewById(R.id.collection_count)
        fun bind(row: FeedRow.CollectionCard) {
            val c = row.collection
            covers.forEachIndexed { i, view ->
                view.setBackgroundColor(PinUtils.placeholderColor("${c.id}$i"))
                val image = row.covers.getOrNull(i)
                if (image == null) {
                    Glide.with(view).clear(view)
                    view.setImageDrawable(null)
                } else {
                    Glide.with(view)
                        .load(image.mainUrl?.let { ImageUrls.sizedUrl(it, if (i == 0) 474 else 236) })
                        .into(view)
                }
            }
            name.text = c.name
            count.text = itemView.resources.getQuantityString(R.plurals.saved_items, c.keys.size, c.keys.size)
            itemView.setOnClickListener { listener.onCollectionClick(c) }
        }
    }

    private inner class DailyHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: View = view.findViewById(R.id.daily_card)
        private val image: ImageView = view.findViewById(R.id.daily_image)
        private val title: TextView = view.findViewById(R.id.daily_title)
        fun bind(row: FeedRow.Daily) {
            title.text = row.image.displayTitle
            card.contentDescription = itemView.context.getString(R.string.wallpaper_of_the_day_desc, row.image.displayTitle)
            card.setOnClickListener { listener.onDailyClick(row.image) }
            Glide.with(image).load(ImageUrls.largeUrl(row.image)).centerCrop().into(image)
        }
    }

    /**
     * Category chips (multi-select), biggest categories first: the first [INTEREST_CHIPS] plus any
     * already picked, then a "+N more" chip that shows the rest. The picks live here until Done,
     * so rebinding keeps them.
     */
    private inner class InterestsHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val chips: ChipGroup = view.findViewById(R.id.interests_chips)
        private val done: MaterialButton = view.findViewById(R.id.interests_done)
        private var picked = mutableSetOf<String>()
        private var boundCategories: List<WallpaperRepository.CategoryInfo>? = null
        private var expanded = false

        init {
            done.setOnClickListener { listener.onInterestsDone(picked.toSet()) }
            view.findViewById<View>(R.id.interests_skip).setOnClickListener { listener.onInterestsSkip() }
        }

        fun bind(row: FeedRow.InterestPicker) {
            if (row.categories == boundCategories) return
            boundCategories = row.categories
            picked = row.selected.filterTo(mutableSetOf()) { path -> row.categories.any { it.path == path } }
            expanded = false
            renderChips()
        }

        private fun renderChips() {
            val categories = boundCategories.orEmpty()
            val shown = if (expanded) categories else categories.filterIndexed { i, c -> i < INTEREST_CHIPS || c.path in picked }
            chips.removeAllViews()
            val inflater = LayoutInflater.from(chips.context)
            shown.forEach { category ->
                val chip = inflater.inflate(R.layout.item_category_chip, chips, false) as Chip
                chip.id = View.generateViewId()
                chip.text = category.name
                chip.isCheckable = true
                chip.isChecked = category.path in picked
                chip.setOnCheckedChangeListener { _, checked ->
                    if (checked) picked += category.path else picked -= category.path
                    renderDone()
                }
                chips.addView(chip)
            }
            val hidden = categories.size - shown.size
            if (hidden > 0) {
                val more = inflater.inflate(R.layout.item_category_chip, chips, false) as Chip
                more.id = View.generateViewId()
                more.text = chips.context.getString(R.string.interests_more, hidden)
                more.isCheckable = false
                more.setOnClickListener { expanded = true; renderChips() }
                chips.addView(more)
            }
            renderDone()
        }

        private fun renderDone() {
            done.isEnabled = picked.isNotEmpty()
            done.alpha = if (done.isEnabled) 1f else DISABLED_ALPHA
        }
    }

    private inner class RecentHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val seeAll: View = view.findViewById(R.id.recent_see_all)
        private val list: RecyclerView = view.findViewById(R.id.recent_list)
        private val thumbs = RecentThumbAdapter()
        init {
            list.layoutManager = LinearLayoutManager(view.context, LinearLayoutManager.HORIZONTAL, false)
            list.adapter = thumbs
            seeAll.setOnClickListener { listener.onRecentSeeAll() }
            view.findViewById<View>(R.id.recent_clear).setOnClickListener { listener.onRecentClear() }
        }
        fun bind(row: FeedRow.Recent) {
            seeAll.isVisible = row.showSeeAll
            thumbs.submit(row.items) { index -> listener.onRecentClick(row.items, index) }
        }
    }

    private class RecentThumbAdapter : RecyclerView.Adapter<RecentThumbAdapter.Holder>() {
        private var items: List<Wallpaper> = emptyList()
        private var onClick: (Int) -> Unit = {}

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val thumb: ImageView = view.findViewById(R.id.thumb)
        }

        fun submit(newItems: List<Wallpaper>, click: (Int) -> Unit) {
            onClick = click
            if (newItems.map { it.key } != items.map { it.key }) {
                items = newItems
                notifyDataSetChanged()
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_recent_thumb, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val image = items[position]
            holder.thumb.setBackgroundColor(PinUtils.placeholderColor(image.key))
            holder.thumb.contentDescription = image.displayTitle
            Glide.with(holder.thumb).load(image.mainUrl?.let { ImageUrls.sizedUrl(it, 236) }).into(holder.thumb)
            holder.itemView.setOnClickListener {
                val index = holder.bindingAdapterPosition
                if (index != RecyclerView.NO_POSITION) onClick(index)
            }
        }

        override fun getItemCount() = items.size
    }

    companion object {
        private const val TYPE_PIN = 0
        private const val TYPE_AD = 1
        private const val TYPE_COLLECTION = 2
        private const val TYPE_HEADING = 3
        private const val TYPE_RECENT = 4
        private const val TYPE_EMPTY = 5
        private const val TYPE_LOADING = 6
        private const val TYPE_SYNC = 7
        private const val TYPE_TABS = 8
        private const val TYPE_SUB = 9
        private const val TYPE_SIZE_FILTERS = 10
        private const val TYPE_DAILY = 11
        private const val TYPE_INTERESTS = 12
        private const val INTEREST_CHIPS = 12
        private const val DISABLED_ALPHA = 0.38f

        private val DIFF = object : DiffUtil.ItemCallback<FeedRow>() {
            override fun areItemsTheSame(oldItem: FeedRow, newItem: FeedRow) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: FeedRow, newItem: FeedRow) = oldItem == newItem
        }

        /** Columns like the website: 2 on phones, 3 from 600dp, 4 from 840dp. */
        private const val SKELETON_ROWS = 3
        private val SKELETON_HEIGHTS_DP = intArrayOf(240, 190, 170, 250, 260, 210)

        fun spanCount(context: Context): Int {
            val width = context.resources.configuration.screenWidthDp
            return when {
                width >= 840 -> 4
                width >= 600 -> 3
                else -> 2
            }
        }

        /**
         * Staggered grid that keeps items in the column they were placed in (new items go to the
         * shortest column), so nothing re-flows as more load.
         */
        fun newLayoutManager(context: Context, insideScrollView: Boolean = false): StaggeredGridLayoutManager =
            if (insideScrollView) {
                // GAP_HANDLING_NONE measures to 0 height inside a NestedScrollView
                StaggeredGridLayoutManager(spanCount(context), StaggeredGridLayoutManager.VERTICAL)
            } else {
                WrapStaggeredGridLayoutManager(spanCount(context), StaggeredGridLayoutManager.VERTICAL).apply {
                    gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_NONE
                }
            }

        fun syncText(context: Context, status: SavedSync.Status, email: String?): String = when (status) {
            SavedSync.Status.ERROR -> context.getString(R.string.sync_error)
            SavedSync.Status.SYNCING -> context.getString(R.string.sync_syncing)
            else -> if (email != null) context.getString(R.string.synced_with, email) else context.getString(R.string.sync_synced)
        }
    }
}
