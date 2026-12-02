package com.limbus.giftoverlay

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.limbus.giftoverlay.data.PackRepository
import com.limbus.giftoverlay.data.RoutePresetRepository
import com.limbus.giftoverlay.databinding.ActivityRouteWizardBinding
import com.limbus.giftoverlay.model.FloorPlan
import com.limbus.giftoverlay.model.PackData
import com.limbus.giftoverlay.model.RoutePreset
import com.limbus.giftoverlay.util.LimbusButtonEffects
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RouteWizardActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SLOT_INDEX = "slot_index"
        const val EXTRA_ROUTE_NAME = "route_name"
        const val EXTRA_MAX_FLOOR = "max_floor"
        private const val GRID_COLUMNS = 3
        private const val PACK_CARD_ASPECT_RATIO = 1.32f // 세로 직사각형(가로:세로 = 1 : 1.32)
    }

    private data class PackCardRefs(
        val packId: String,
        val cardView: LinearLayout,
        val labelView: TextView,
        val selectOverlay: View
    )

    private class PortraitCardFrame(
        context: Context,
        private val heightRatio: Float
    ) : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = (w * heightRatio).toInt().coerceAtLeast(1)
            val exactH = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            super.onMeasure(widthMeasureSpec, exactH)
        }
    }

    private lateinit var binding: ActivityRouteWizardBinding
    private lateinit var packRepository: PackRepository
    private lateinit var routeRepository: RoutePresetRepository
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var slotIndex: Int = 0
    private var routeName: String = ""
    private var maxFloor: Int = 15
    private var currentFloor: Int = 1
    private var renderGeneration: Int = 0

    // 층별 임시 저장 맵: floor -> FloorPlan
    private val draftPlans = mutableMapOf<Int, FloorPlan>()
    private var selectedPackId: String? = null
    private val selectedGiftIds = linkedSetOf<String>()
    private val currentPackCards = mutableListOf<PackCardRefs>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRouteWizardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        packRepository = PackRepository(this).also { it.ensureDefaultFilesAndLoad() }
        routeRepository = RoutePresetRepository(this)

        slotIndex = intent.getIntExtra(EXTRA_SLOT_INDEX, 0)
        routeName = intent.getStringExtra(EXTRA_ROUTE_NAME).orEmpty().ifBlank { "루트 ${slotIndex + 1}" }
        maxFloor = 15

        val existing = routeRepository.getSlot(slotIndex)
        for (fp in existing.floors) {
            if (fp.floor in 1..maxFloor) {
                draftPlans[fp.floor] = fp
            }
        }

        binding.tvWizardName.text = routeName
        setupButtons()
        LimbusButtonEffects.applyToAllButtons(binding.root)
        loadFloor(1)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun setupButtons() {
        binding.btnWizardCancel.setOnClickListener {
            finish()
        }

        binding.btnWizardPrev.setOnClickListener {
            if (currentFloor > 1) {
                saveCurrentFloorSelection()
                loadFloor(currentFloor - 1)
            }
        }

        binding.btnWizardSkip.setOnClickListener {
            draftPlans.remove(currentFloor)
            if (currentFloor < maxFloor) {
                loadFloor(currentFloor + 1)
            }
        }

        binding.btnWizardNext.setOnClickListener {
            saveCurrentFloorSelection()
            if (currentFloor < maxFloor) {
                loadFloor(currentFloor + 1)
            } else {
                val finalPlans = draftPlans.values.sortedBy { it.floor }
                routeRepository.saveSlot(
                    slotIndex,
                    RoutePreset(
                        slotIndex = slotIndex,
                        name = routeName,
                        maxFloor = maxFloor,
                        floors = finalPlans
                    )
                )
                routeRepository.setSelectedSlotIndex(slotIndex)
                finish()
            }
        }
    }

    private fun saveCurrentFloorSelection() {
        val pid = selectedPackId
        if (!pid.isNullOrBlank()) {
            draftPlans[currentFloor] = FloorPlan(
                floor = currentFloor,
                packId = pid,
                giftIds = selectedGiftIds.toList()
            )
        } else {
            draftPlans.remove(currentFloor)
        }
    }

    private fun loadFloor(floor: Int) {
        currentFloor = floor
        binding.tvWizardFloor.text = "${currentFloor}층 / ${maxFloor}층"

        val saved = draftPlans[currentFloor]
        selectedPackId = saved?.packId
        selectedGiftIds.clear()
        if (saved != null) {
            selectedGiftIds.addAll(saved.giftIds)
        }

        val isFirst = currentFloor == 1
        val isLast = currentFloor == maxFloor
        binding.btnWizardPrev.visibility = if (isFirst) View.GONE else View.VISIBLE
        binding.btnWizardSkip.visibility = if (isLast) View.GONE else View.VISIBLE
        binding.btnWizardNext.text = if (isLast) "완료" else "다음 층"

        renderPackGrid()
        renderGiftIcons()
        binding.scrollPackList.post { binding.scrollPackList.scrollTo(0, 0) }
    }

    private fun renderPackGrid() {
        renderGeneration++
        val gen = renderGeneration
        val container = binding.layoutPackList
        container.removeAllViews()
        currentPackCards.clear()

        val floorPacks = packRepository.getAllPacks().filter { it.floors.contains(currentFloor) }
        val gap = dp(8)

        var idx = 0
        while (idx < floorPacks.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = gap
                }
            }

            for (col in 0 until GRID_COLUMNS) {
                val packIndex = idx + col
                if (packIndex < floorPacks.size) {
                    val pack = floorPacks[packIndex]
                    val card = createPackCard(pack, gen)
                    val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (col < GRID_COLUMNS - 1) marginEnd = gap
                    }
                    card.layoutParams = lp
                    row.addView(card)
                } else {
                    // 마지막 줄 빈 칸 균형 맞추기
                    val spacer = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                            if (col < GRID_COLUMNS - 1) marginEnd = gap
                        }
                    }
                    row.addView(spacer)
                }
            }

            container.addView(row)
            idx += GRID_COLUMNS
        }
    }

    private fun createPackCard(pack: PackData, gen: Int): LinearLayout {
        val cornerPx = dp(6).toFloat()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToOutline = true
            isClickable = true
            isFocusable = true
        }

        // 1) 상단 직사각형 팩 이미지 영역
        val imageFrame = PortraitCardFrame(this, PACK_CARD_ASPECT_RATIO).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#2A1E19"),
                    Color.parseColor("#140E0C")
                )
            )
        }

        // 커버 이미지가 없을 때 보여줄 림버스 스타일 카드 폴백(전용 기프트 미니 미리보기 or 층 배지)
        val fallbackView = buildPackFallbackArt(pack)
        imageFrame.addView(fallbackView)

        val packImageView = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        imageFrame.addView(packImageView)

        // 선택 시 이미지 위 은은한 붉은/금빛 하이라이트 오버레이
        val selectOverlay = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#33B71C1C"))
            visibility = View.GONE
        }
        imageFrame.addView(selectOverlay)

        // 비동기로 팩 커버 이미지 로드 (있으면 폴백 대신 표시)
        uiScope.launch {
            val bmp = withContext(Dispatchers.IO) { packRepository.loadPackImage(pack) }
            if (gen == renderGeneration && bmp != null) {
                packImageView.setImageBitmap(bmp)
                packImageView.visibility = View.VISIBLE
                fallbackView.visibility = View.GONE
            }
        }

        // 2) 이미지 아래 살짝 작은 팩 이름 영역
        val labelView = TextView(this).apply {
            text = pack.packName
            textSize = 11f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            minHeight = dp(34)
            setPadding(dp(4), dp(4), dp(4), dp(5))
            setLineSpacing(0f, 1.05f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        card.addView(imageFrame)
        card.addView(labelView)

        val refs = PackCardRefs(
            packId = pack.packId,
            cardView = card,
            labelView = labelView,
            selectOverlay = selectOverlay
        )
        currentPackCards.add(refs)
        updateCardSelectionVisual(refs, pack.packId == selectedPackId)

        LimbusButtonEffects.attachFlameEffectToView(card, cornerPx)
        card.setOnClickListener {
            if (selectedPackId == pack.packId) {
                selectedPackId = null
                selectedGiftIds.clear()
            } else {
                selectedPackId = pack.packId
                selectedGiftIds.clear()
            }
            refreshPackSelectionVisuals()
            renderGiftIcons()
        }

        return card
    }

    private fun buildPackFallbackArt(pack: PackData): View {
        val root = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // 상단 얇은 황동 장식 바
        val topBar = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(3),
                Gravity.TOP
            )
            setBackgroundColor(Color.parseColor("#66C89B54"))
        }
        root.addView(topBar)

        val giftBitmaps = pack.gifts.mapNotNull { packRepository.loadGiftIcon(it) }.take(4)
        if (giftBitmaps.isNotEmpty()) {
            val grid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                ).apply {
                    val p = dp(8)
                    setMargins(p, p, p, p)
                }
            }
            val iconSize = if (giftBitmaps.size == 1) dp(48) else dp(34)
            val cols = if (giftBitmaps.size == 1) 1 else 2
            var i = 0
            while (i < giftBitmaps.size) {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (i > 0) topMargin = dp(4)
                    }
                }
                for (c in 0 until cols) {
                    val idx = i + c
                    if (idx >= giftBitmaps.size) break
                    val iv = ImageView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                            if (c > 0) marginStart = dp(4)
                        }
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setImageBitmap(giftBitmaps[idx])
                    }
                    r.addView(iv)
                }
                grid.addView(r)
                i += cols
            }
            root.addView(grid)
        } else {
            // 전용 기프트 아이콘이 없는 일반 팩용 미니멀 층 배지
            val badge = TextView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                val minF = pack.floors.minOrNull() ?: currentFloor
                val maxF = pack.floors.maxOrNull() ?: currentFloor
                text = if (minF == maxF) "${minF}F" else "${minF}-${maxF}F"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#88D4AF6A"))
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#44120D0B"))
                    setStroke(dp(1), Color.parseColor("#44C89B54"))
                    cornerRadius = dp(4).toFloat()
                }
            }
            root.addView(badge)
        }

        return root
    }

    private fun refreshPackSelectionVisuals() {
        for (refs in currentPackCards) {
            updateCardSelectionVisual(refs, refs.packId == selectedPackId)
        }
    }

    private fun updateCardSelectionVisual(refs: PackCardRefs, isSelected: Boolean) {
        val cornerPx = dp(6).toFloat()
        refs.cardView.background = GradientDrawable().apply {
            setColor(if (isSelected) Color.parseColor("#8A1C21") else Color.parseColor("#E61A1412"))
            setStroke(
                dp(if (isSelected) 2 else 1),
                if (isSelected) Color.parseColor("#F0C878") else Color.parseColor("#558C6B3B")
            )
            cornerRadius = cornerPx
        }
        refs.cardView.setPadding(
            dp(if (isSelected) 2 else 1),
            dp(if (isSelected) 2 else 1),
            dp(if (isSelected) 2 else 1),
            dp(if (isSelected) 2 else 1)
        )
        refs.labelView.setBackgroundColor(
            if (isSelected) Color.parseColor("#8A1C21") else Color.parseColor("#E616110F")
        )
        refs.labelView.setTextColor(
            if (isSelected) Color.parseColor("#FFF6E5") else Color.parseColor("#DFC8A2")
        )
        refs.labelView.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
        refs.selectOverlay.visibility = if (isSelected) View.VISIBLE else View.GONE
    }

    private fun renderGiftIcons() {
        val pack: PackData? = packRepository.getPackById(selectedPackId)
        val container = binding.layoutGiftIcons
        container.removeAllViews()

        if (pack == null || pack.gifts.isEmpty()) {
            binding.scrollGiftIcons.visibility = View.GONE
            return
        }

        binding.scrollGiftIcons.visibility = View.VISIBLE
        val size = dp(54)

        for (gift in pack.gifts) {
            val isBlue = selectedGiftIds.contains(gift.id)
            val cell = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = dp(8)
                }
                background = GradientDrawable().apply {
                    setColor(if (isBlue) Color.parseColor("#AA133B7C") else Color.parseColor("#881E1E26"))
                    setStroke(
                        dp(2),
                        if (isBlue) Color.parseColor("#FF3B82F6") else Color.parseColor("#66C9A96E")
                    )
                    cornerRadius = dp(6).toFloat()
                }
                setOnClickListener {
                    if (selectedGiftIds.contains(gift.id)) {
                        selectedGiftIds.remove(gift.id)
                    } else {
                        selectedGiftIds.add(gift.id)
                    }
                    renderGiftIcons()
                }
            }

            val bmp = packRepository.loadGiftIcon(gift)
            if (bmp != null) {
                val iv = ImageView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    ).apply {
                        val inset = dp(2)
                        setMargins(inset, inset, inset, inset)
                    }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageBitmap(bmp)
                    if (isBlue) {
                        setColorFilter(Color.parseColor("#882563EB"), PorterDuff.Mode.SRC_ATOP)
                    } else {
                        clearColorFilter()
                    }
                }
                cell.addView(iv)
            } else {
                val tv = TextView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    gravity = Gravity.CENTER
                    text = gift.name.take(3)
                    textSize = 10f
                    setTextColor(if (isBlue) Color.WHITE else Color.parseColor("#F0E6D2"))
                }
                cell.addView(tv)
            }

            container.addView(cell)
        }
    }
}
