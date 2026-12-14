package com.zappix.store

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load

enum class InstallState { NOT_INSTALLED, INSTALLED, UPDATE }

data class AppItem(val app: StoreApp, val state: InstallState)

class AppAdapter(
    private val onFocused: (StoreApp, Int) -> Unit,
    private val onClicked: (StoreApp) -> Unit,
    private val onUpPressed: () -> Boolean
) : ListAdapter<AppItem, AppAdapter.AppViewHolder>(Diff) {

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = getItem(position).app.id.toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        return AppViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_app_card, parent, false)
        )
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) =
        holder.bind(getItem(position), loadArtwork = true)

    override fun onBindViewHolder(holder: AppViewHolder, position: Int, payloads: MutableList<Any>) {
        // A state-only change (Installed/Update badge) must not reload the artwork.
        holder.bind(getItem(position), loadArtwork = payloads.isEmpty())
    }

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val artwork: ImageView = itemView.findViewById(R.id.appArtwork)
        private val name: TextView = itemView.findViewById(R.id.appName)
        private val subtitle: TextView = itemView.findViewById(R.id.appSubtitle)
        private val glow: View = itemView.findViewById(R.id.focusFrame)
        /** The icon tile: the only part of the card that is highlighted and pops forward on focus. */
        private val tile: View = itemView.findViewById(R.id.cardFrame)
        /** Dim over the artwork of cards that are not focused. */
        private val dim: View = itemView.findViewById(R.id.appDim)
        private val badge: TextView = itemView.findViewById(R.id.installedBadge)
        private val density = itemView.resources.displayMetrics.density
        private var item: AppItem? = null

        init {
            // android:clipToOutline in XML only works on API 31+; this works on every version.
            artwork.clipToOutline = true
            itemView.setOnFocusChangeListener { _, focused ->
                applyFocusState(focused, animate = true)
                val position = bindingAdapterPosition
                if (focused && position != RecyclerView.NO_POSITION) {
                    item?.let { onFocused(it.app, position) }
                }
            }
            itemView.setOnClickListener { item?.let { onClicked(it.app) } }
            itemView.setOnKeyListener { _, keyCode, event ->
                keyCode == KeyEvent.KEYCODE_DPAD_UP && event.action == KeyEvent.ACTION_DOWN && onUpPressed()
            }
        }

        fun bind(item: AppItem, loadArtwork: Boolean) {
            this.item = item
            name.text = item.app.name
            subtitle.text = item.app.priceLabel ?: itemView.context.getString(
                when (item.app.type) {
                    AppType.FREE -> R.string.zx_card_free
                    AppType.SUBSCRIPTION -> R.string.zx_card_subscription
                    AppType.ADULT -> R.string.zx_card_adult
                    AppType.TOOLS -> R.string.zx_card_tools
                }
            )
            when (item.state) {
                InstallState.INSTALLED -> {
                    badge.setText(R.string.zx_badge_installed)
                    badge.setBackgroundResource(R.drawable.bg_installed_badge)
                    badge.setTextColor(ContextCompat.getColor(itemView.context, R.color.zx_badge_installed_text))
                    badge.visibility = View.VISIBLE
                }
                InstallState.UPDATE -> {
                    badge.setText(R.string.zx_badge_update)
                    badge.setBackgroundResource(R.drawable.bg_update_badge)
                    badge.setTextColor(ContextCompat.getColor(itemView.context, R.color.zx_badge_update_text))
                    badge.visibility = View.VISIBLE
                }
                InstallState.NOT_INSTALLED -> badge.visibility = View.GONE
            }
            if (loadArtwork) {
                artwork.load(item.app.iconUrl.ifBlank { null }) {
                    crossfade(false)
                    allowHardware(true)
                    size(420, 420)
                }
            }
            // Recycled views must never keep a half-finished focus animation.
            applyFocusState(itemView.hasFocus(), animate = false)
        }

        private fun applyFocusState(focused: Boolean, animate: Boolean) {
            val scale = if (focused) FOCUS_SCALE else 1f
            val lift = if (focused) -FOCUS_LIFT_DP * density else 0f
            // translationZ only changes drawing order here (no outline, so no shadow).
            itemView.translationZ = if (focused) 8f * density else 0f
            tile.animate().cancel()
            glow.animate().cancel()
            dim.animate().cancel()
            // The title stays outside the highlight; it only brightens via its colour selector.
            if (animate) {
                tile.animate()
                    .scaleX(scale)
                    .scaleY(scale)
                    .translationY(lift)
                    .setInterpolator(FOCUS_INTERPOLATOR)
                    .setDuration(if (focused) 160L else 120L)
                    .start()
                dim.animate().alpha(if (focused) 0f else 1f).setDuration(120L).start()
                if (focused) {
                    glow.visibility = View.VISIBLE
                    glow.animate().alpha(1f).setDuration(120L).start()
                } else {
                    glow.animate().alpha(0f).setDuration(90L)
                        .withEndAction { if (!itemView.hasFocus()) glow.visibility = View.INVISIBLE }
                        .start()
                }
            } else {
                tile.scaleX = scale
                tile.scaleY = scale
                tile.translationY = lift
                dim.alpha = if (focused) 0f else 1f
                glow.alpha = if (focused) 1f else 0f
                glow.visibility = if (focused) View.VISIBLE else View.INVISIBLE
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<AppItem>() {
        override fun areItemsTheSame(oldItem: AppItem, newItem: AppItem) = oldItem.app.id == newItem.app.id
        override fun areContentsTheSame(oldItem: AppItem, newItem: AppItem) = oldItem == newItem
        override fun getChangePayload(oldItem: AppItem, newItem: AppItem): Any? =
            if (oldItem.app == newItem.app) PAYLOAD_STATE else null
    }

    companion object {
        /** Icon-tile focus scale. The row padding and card gap are sized for this plus the halo. */
        const val FOCUS_SCALE = 1.08f
        /** Upward lift of a focused icon tile, in dp. */
        const val FOCUS_LIFT_DP = 4f
        private const val PAYLOAD_STATE = "state"
        private val FOCUS_INTERPOLATOR = DecelerateInterpolator(1.6f)
    }
}
