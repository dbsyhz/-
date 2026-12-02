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
import android.widget.Toast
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
        private const val GRID_COLUMNS = 4
        private const val PACK_CARD_ASPECT_RATIO = 1.32f
        private const val STEP_LATE_POOL = 5 // 5~15층 통합 선택 단계
        private const val MAX_LATE_PACKS = 11

        private val CHAPTER_ORDER = listOf(
            "1장 관련 팩",
            "2장 관련 팩",
            "3장 관련 팩",
            "3.5장 관련 팩",
            "4장 관련 팩",
            "4.5장 관련 팩",
            "5장 관련 팩",
            "5.5장 관련 팩",
            "6장 관련 팩",
            "6.5장 관련 팩",
            "7장 관련 팩",
            "7.5장 관련 팩",
            "8장 관련 팩",
            "8.5장 관련 팩",
            "9장 관련 팩",
            "9.5장 관련 팩",
            "발푸르기스의 밤",
            "거울굴절철도",
            "기타"
        )

        private val PACK_CHAPTER_MAP: Map<String, String> = mapOf(
            // 1장
            "속하지 못하는" to "1장 관련 팩",
            "잊혀진 자들" to "1장 관련 팩",
            // 2장
            "공장 자동화" to "2장 관련 팩",
            "사랑할 수 없는" to "2장 관련 팩",
            "카지노 푸어" to "2장 관련 팩",
            // 3장
            "신앙과 침식" to "3장 관련 팩",
            "마주하지 않는" to "3장 관련 팩",
            "못과 망치" to "3장 관련 팩",
            // 3.5장
            "헬스치킨" to "3.5장 관련 팩",
            // 4장
            "낙화" to "4장 관련 팩",
            "변하지 않는" to "4장 관련 팩",
            "둥지, 공방, 기술" to "4장 관련 팩",
            "흘리는 것들" to "4장 관련 팩",
            "개화하는 녹림" to "4장 관련 팩",
            // 4.5장
            "우.미.다" to "4.5장 관련 팩",
            "우.미.다 게.판" to "4.5장 관련 팩",
            // 5장
            "기어오는 심연" to "5장 관련 팩",
            "악으로 규정되는" to "5장 관련 팩",
            "레이크 월드" to "5장 관련 팩",
            "핏물진 비린내" to "5장 관련 팩",
            // 5.5장
            "20번구의 기적" to "5.5장 관련 팩",
            "20번구의 기적 BokGak" to "5.5장 관련 팩",
            "육참골단" to "5.5장 관련 팩",
            "육참골단 BokGak" to "5.5장 관련 팩",
            // 6장
            "저택의 부산물" to "6장 관련 팩",
            "어느 세계" to "6장 관련 팩",
            "마음이 어긋나는" to "6장 관련 팩",
            // 6.5장
            "시간살인시간" to "6.5장 관련 팩",
            "시간살인시간 BokGak" to "6.5장 관련 팩",
            "워프특급 살인사건" to "6.5장 관련 팩",
            "워프특급 살인사건 BokGak" to "6.5장 관련 팩",
            // 7장
            "다시 열린 라만차랜드" to "7장 관련 팩",
            "끝나지 않는 행렬" to "7장 관련 팩",
            "꿈이 끝나는" to "7장 관련 팩",
            "축복의 카니발" to "7장 관련 팩",
            "라만차랜드의 주인" to "7장 관련 팩",
            "혈귀가 되지 못한 자들" to "7장 관련 팩",
            // 7.5장
            "LCB 정기검진" to "7.5장 관련 팩",
            "LCB 정기검진 BokGak" to "7.5장 관련 팩",
            "심야청소" to "7.5장 관련 팩",
            "심야청소 BokGak" to "7.5장 관련 팩",
            // 8장
            "사대 가문과 욕망" to "8장 관련 팩",
            "바라볼 수밖에 없는" to "8장 관련 팩",
            "현혹, 방황, 불신" to "8장 관련 팩",
            "삽시호" to "8장 관련 팩",
            "N사 신 구인회" to "8장 관련 팩",
            // 8.5장
            "절차탁춘" to "8.5장 관련 팩",
            // 9장
            "교본" to "9장 관련 팩",
            "검과 작품" to "9장 관련 팩",
            "끊어지지 않는" to "9장 관련 팩",
            "오픈런" to "9장 관련 팩",
            "번잡한 색채" to "9장 관련 팩",
            "보존의 신념" to "9장 관련 팩",
            "탐식의 재림" to "9장 관련 팩",
            // 9.5장
            "타래 엮기" to "9.5장 관련 팩",
            "경험기억" to "9.5장 관련 팩",
            // 발푸르기스의 밤
            "자색 정오의 시련" to "발푸르기스의 밤",
            "탄환이 찍은 마침표" to "발푸르기스의 밤",
            "증오와 절망" to "발푸르기스의 밤",
            "호박색 어스름의 시련" to "발푸르기스의 밤",
            "새벽 뒤 꿰뚫어 오는 쐐기" to "발푸르기스의 밤",
            "녹빛 여명의 시련" to "발푸르기스의 밤",
            "어느 도서관의 어떤 책 속으로" to "발푸르기스의 밤",
            "코드 퍼플" to "발푸르기스의 밤",
            // 거울굴절철도
            "1호선" to "거울굴절철도",
            "1호선 : 광기" to "거울굴절철도",
            "2호선" to "거울굴절철도",
            "영겁의 굴레" to "거울굴절철도",
            "3호선" to "거울굴절철도",
            "3호선 - 종착역" to "거울굴절철도",
            "4호선 - 제 3 구간" to "거울굴절철도",
            "4호선 - 제 4 구간" to "거울굴절철도",
            "5호선" to "거울굴절철도"
        )
    }

    private data class PackCardRefs(
        val packId: String,
        val cardView: LinearLayout,
        val labelView: TextView,
        val selectOverlay: View,
        val badgeView: TextView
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
    private var currentStep: Int = 1 // 1..4 = 개별 층, 5 = 5~15층 최대 11개 일괄 선택
    private var renderGeneration: Int = 0

    // 1~4층 개별 선택 저장
    private val earlyPlans = mutableMapOf<Int, FloorPlan>()
    private var selectedEarlyPackId: String? = null
    private val selectedEarlyGiftIds = linkedSetOf<String>()

    // 5~15층 최대 11개 일괄 선택 저장: packId -> 선택된 목표 에고기프트 ID 집합
    private val lateSelections = linkedMapOf<String, MutableSet<String>>()
    private var focusedLatePackId: String? = null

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
        for (fp in existing.floors.sortedBy { it.floor }) {
            if (fp.floor in 1..4) {
                earlyPlans[fp.floor] = fp
            } else if (fp.floor in 5..15 && lateSelections.size < MAX_LATE_PACKS) {
                if (fp.packId.isNotBlank() && !lateSelections.containsKey(fp.packId)) {
                    lateSelections[fp.packId] = fp.giftIds.toMutableSet()
                }
            }
        }

        binding.tvWizardName.text = routeName
        setupButtons()
        LimbusButtonEffects.applyToAllButtons(binding.root)
        loadStep(1)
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
            if (currentStep > 1) {
                saveCurrentStep()
                loadStep(currentStep - 1)
            }
        }

        binding.btnWizardSkip.setOnClickListener {
            if (currentStep in 1..4) {
                earlyPlans.remove(currentStep)
                loadStep(currentStep + 1)
            }
        }

        binding.btnWizardNext.setOnClickListener {
            saveCurrentStep()
            if (currentStep < STEP_LATE_POOL) {
                loadStep(currentStep + 1)
            } else {
                saveFinalPresetAndFinish()
            }
        }
    }

    private fun saveCurrentStep() {
        if (currentStep in 1..4) {
            val pid = selectedEarlyPackId
            if (!pid.isNullOrBlank()) {
                earlyPlans[currentStep] = FloorPlan(
                    floor = currentStep,
                    packId = pid,
                    giftIds = selectedEarlyGiftIds.toList()
                )
                // 이전 층에서 새로 선택한 팩이 이후 층(또는 5~15층 풀)에 중복되어 있으면 자동 제거
                for (laterFloor in (currentStep + 1)..4) {
                    if (earlyPlans[laterFloor]?.packId == pid) {
                        earlyPlans.remove(laterFloor)
                    }
                }
                lateSelections.remove(pid)
                if (focusedLatePackId == pid) {
                    focusedLatePackId = lateSelections.keys.lastOrNull()
                }
            } else {
                earlyPlans.remove(currentStep)
            }
        }
    }

    private fun saveFinalPresetAndFinish() {
        val earlyUsedIds = earlyPlans.values.map { it.packId }.toSet()
        val finalPlans = mutableListOf<FloorPlan>()

        for (fl in 1..4) {
            earlyPlans[fl]?.let { finalPlans.add(it) }
        }

        var nextFloor = 5
        for ((packId, giftIds) in lateSelections) {
            if (nextFloor > 15) break
            if (packId in earlyUsedIds) continue
            finalPlans.add(
                FloorPlan(
                    floor = nextFloor,
                    packId = packId,
                    giftIds = giftIds.toList()
                )
            )
            nextFloor++
        }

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

    private fun updateStepHeader() {
        if (currentStep in 1..4) {
            binding.tvWizardFloor.text = "${currentStep}층 / ${maxFloor}층"
        } else {
            binding.tvWizardFloor.text = "5~15층 (${lateSelections.size} / $MAX_LATE_PACKS)"
        }
    }

    private fun loadStep(step: Int) {
        currentStep = step
        updateStepHeader()

        if (currentStep in 1..4) {
            val saved = earlyPlans[currentStep]
            selectedEarlyPackId = saved?.packId
            selectedEarlyGiftIds.clear()
            if (saved != null) {
                selectedEarlyGiftIds.addAll(saved.giftIds)
            }
        } else {
            val earlyUsedIds = earlyPlans.values.map { it.packId }.toSet()
            earlyUsedIds.forEach { lateSelections.remove(it) }
            if (focusedLatePackId == null || !lateSelections.containsKey(focusedLatePackId)) {
                focusedLatePackId = lateSelections.keys.lastOrNull()
            }
        }

        val isFirst = currentStep == 1
        val isLatePool = currentStep == STEP_LATE_POOL
        binding.btnWizardPrev.visibility = if (isFirst) View.GONE else View.VISIBLE
        binding.btnWizardSkip.visibility = if (isLatePool) View.GONE else View.VISIBLE
        binding.btnWizardNext.text = if (isLatePool) "완료" else "다음 층"

        renderPackGrid()
        renderGiftIcons()
        binding.scrollPackList.post { binding.scrollPackList.scrollTo(0, 0) }
    }

    private fun getAvailablePacksForCurrentStep(): List<PackData> {
        val all = packRepository.getAllPacks()
        return if (currentStep in 1..4) {
            val excludedIds = (1 until currentStep).mapNotNull { earlyPlans[it]?.packId }.toSet()
            all.filter { it.floors.contains(currentStep) && it.packId !in excludedIds }
        } else {
            val excludedIds = (1..4).mapNotNull { earlyPlans[it]?.packId }.toSet()
            all.filter { pack -> pack.floors.any { it in 5..15 } && pack.packId !in excludedIds }
        }
    }

    private fun resolveChapterSection(pack: PackData): String =
        PACK_CHAPTER_MAP[pack.packName] ?: "기타"

    private fun renderPackGrid() {
        renderGeneration++
        val gen = renderGeneration
        val container = binding.layoutPackList
        container.removeAllViews()
        currentPackCards.clear()

        val floorPacks = getAvailablePacksForCurrentStep()
        val grouped = floorPacks.groupBy { resolveChapterSection(it) }
        val gap = dp(6)
        var renderedSections = 0

        for (sectionTitle in CHAPTER_ORDER) {
            val sectionPacks = grouped[sectionTitle].orEmpty()
            if (sectionPacks.isEmpty()) continue

            // 섹션 제목 + 구분선
            val headerTv = TextView(this).apply {
                text = sectionTitle
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#E6C07B"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = if (renderedSections == 0) dp(2) else dp(12)
                    bottomMargin = dp(4)
                }
            }
            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(1)
                ).apply {
                    bottomMargin = dp(8)
                }
                setBackgroundColor(Color.parseColor("#55C89B54"))
            }
            container.addView(headerTv)
            container.addView(divider)
            renderedSections++

            var idx = 0
            while (idx < sectionPacks.size) {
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
                    if (packIndex < sectionPacks.size) {
                        val pack = sectionPacks[packIndex]
                        val card = createPackCard(pack, gen)
                        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (col < GRID_COLUMNS - 1) marginEnd = gap
                        }
                        card.layoutParams = lp
                        row.addView(card)
                    } else {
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
    }

    private fun createPackCard(pack: PackData, gen: Int): LinearLayout {
        val cornerPx = dp(6).toFloat()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToOutline = true
            isClickable = true
            isFocusable = true
        }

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

        val selectOverlay = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#33B71C1C"))
            visibility = View.GONE
        }
        imageFrame.addView(selectOverlay)

        // 우측 상단 선택/기프트 개수 배지 (5~15층 다중 선택 시 직관적 표시)
        val badgeView = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                val m = dp(3)
                setMargins(m, m, m, m)
            }
            textSize = 9.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFF6E5"))
            setPadding(dp(4), dp(1), dp(4), dp(1))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC8A1C21"))
                setStroke(dp(1), Color.parseColor("#F0C878"))
                cornerRadius = dp(4).toFloat()
            }
            visibility = View.GONE
        }
        imageFrame.addView(badgeView)

        uiScope.launch {
            val bmp = withContext(Dispatchers.IO) { packRepository.loadPackImageRemoteOrCache(pack) }
            if (gen == renderGeneration && bmp != null) {
                packImageView.setImageBitmap(bmp)
                packImageView.visibility = View.VISIBLE
                fallbackView.visibility = View.GONE
            }
        }

        val labelView = TextView(this).apply {
            text = pack.packName
            textSize = 10f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            minHeight = dp(30)
            setPadding(dp(3), dp(3), dp(3), dp(4))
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
            selectOverlay = selectOverlay,
            badgeView = badgeView
        )
        currentPackCards.add(refs)
        updateCardSelectionVisual(refs)

        LimbusButtonEffects.attachFlameEffectToView(card, cornerPx)
        card.setOnClickListener {
            onPackCardClicked(pack)
        }

        return card
    }

    private fun onPackCardClicked(pack: PackData) {
        if (currentStep in 1..4) {
            if (selectedEarlyPackId == pack.packId) {
                selectedEarlyPackId = null
                selectedEarlyGiftIds.clear()
            } else {
                selectedEarlyPackId = pack.packId
                selectedEarlyGiftIds.clear()
            }
        } else {
            val alreadySelected = lateSelections.containsKey(pack.packId)
            if (!alreadySelected) {
                if (lateSelections.size >= MAX_LATE_PACKS) {
                    Toast.makeText(this, "5~15층 팩은 최대 ${MAX_LATE_PACKS}개까지 선택할 수 있습니다.", Toast.LENGTH_SHORT).show()
                    return
                }
                lateSelections[pack.packId] = linkedSetOf()
                focusedLatePackId = pack.packId
            } else if (focusedLatePackId != pack.packId && pack.gifts.isNotEmpty()) {
                // 이미 선택된 다른 팩을 누르면 해당 팩의 에고기프트를 하단에 띄워 편집
                focusedLatePackId = pack.packId
            } else {
                // 현재 포커스된 팩을 한 번 더 누르면 선택 해제
                lateSelections.remove(pack.packId)
                focusedLatePackId = lateSelections.keys.lastOrNull()
            }
            updateStepHeader()
        }
        refreshPackSelectionVisuals()
        renderGiftIcons()
    }

    private fun buildPackFallbackArt(pack: PackData): View {
        val root = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(3),
                Gravity.TOP
            )
            setBackgroundColor(Color.parseColor("#66C89B54"))
        }
        root.addView(topBar)

        val badge = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            val minF = pack.floors.minOrNull() ?: currentStep
            val maxF = pack.floors.maxOrNull() ?: currentStep
            text = if (minF == maxF) "${minF}F" else "${minF}-${maxF}F"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#88D4AF6A"))
            setPadding(dp(7), dp(3), dp(7), dp(3))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#44120D0B"))
                setStroke(dp(1), Color.parseColor("#44C89B54"))
                cornerRadius = dp(4).toFloat()
            }
        }
        root.addView(badge)

        return root
    }

    private fun refreshPackSelectionVisuals() {
        for (refs in currentPackCards) {
            updateCardSelectionVisual(refs)
        }
    }

    private fun updateCardSelectionVisual(refs: PackCardRefs) {
        val cornerPx = dp(6).toFloat()
        val isSelected: Boolean
        val isFocused: Boolean
        val giftCount: Int

        if (currentStep in 1..4) {
            isSelected = refs.packId == selectedEarlyPackId
            isFocused = isSelected
            giftCount = if (isSelected) selectedEarlyGiftIds.size else 0
        } else {
            val gifts = lateSelections[refs.packId]
            isSelected = gifts != null
            isFocused = isSelected && refs.packId == focusedLatePackId
            giftCount = gifts?.size ?: 0
        }

        val strokeDp = when {
            isFocused -> 2
            isSelected -> 2
            else -> 1
        }
        val strokeColor = when {
            isFocused -> Color.parseColor("#FFD97D")
            isSelected -> Color.parseColor("#C89B54")
            else -> Color.parseColor("#558C6B3B")
        }
        val labelBg = when {
            isFocused -> Color.parseColor("#8A1C21")
            isSelected -> Color.parseColor("#5A161A")
            else -> Color.parseColor("#E616110F")
        }

        refs.cardView.background = GradientDrawable().apply {
            setColor(if (isSelected) labelBg else Color.parseColor("#E61A1412"))
            setStroke(dp(strokeDp), strokeColor)
            cornerRadius = cornerPx
        }
        refs.cardView.setPadding(dp(strokeDp), dp(strokeDp), dp(strokeDp), dp(strokeDp))
        refs.labelView.setBackgroundColor(labelBg)
        refs.labelView.setTextColor(
            if (isSelected) Color.parseColor("#FFF6E5") else Color.parseColor("#DFC8A2")
        )
        refs.labelView.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
        refs.selectOverlay.visibility = if (isSelected) View.VISIBLE else View.GONE

        if (isSelected && currentStep == STEP_LATE_POOL) {
            refs.badgeView.visibility = View.VISIBLE
            refs.badgeView.text = if (giftCount > 0) "✓ $giftCount" else "✓"
        } else {
            refs.badgeView.visibility = View.GONE
        }
    }

    private fun renderGiftIcons() {
        val activePackId = if (currentStep in 1..4) selectedEarlyPackId else focusedLatePackId
        val activeGiftSet: MutableSet<String>? = if (currentStep in 1..4) {
            if (selectedEarlyPackId != null) selectedEarlyGiftIds else null
        } else {
            focusedLatePackId?.let { lateSelections[it] }
        }

        val pack: PackData? = packRepository.getPackById(activePackId)
        val container = binding.layoutGiftIcons
        container.removeAllViews()

        if (pack == null || pack.gifts.isEmpty() || activeGiftSet == null) {
            binding.scrollGiftIcons.visibility = View.GONE
            return
        }

        binding.scrollGiftIcons.visibility = View.VISIBLE
        val size = dp(54)

        for (gift in pack.gifts) {
            val isBlue = activeGiftSet.contains(gift.id)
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
                    if (activeGiftSet.contains(gift.id)) {
                        activeGiftSet.remove(gift.id)
                    } else {
                        activeGiftSet.add(gift.id)
                    }
                    refreshPackSelectionVisuals()
                    renderGiftIcons()
                }
            }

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
            val iv = ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                ).apply {
                    val inset = dp(2)
                    setMargins(inset, inset, inset, inset)
                }
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (isBlue) {
                    setColorFilter(Color.parseColor("#882563EB"), PorterDuff.Mode.SRC_ATOP)
                } else {
                    clearColorFilter()
                }
                visibility = View.GONE
            }
            cell.addView(tv)
            cell.addView(iv)

            val cachedBmp = packRepository.loadGiftIcon(gift)
            if (cachedBmp != null) {
                iv.setImageBitmap(cachedBmp)
                iv.visibility = View.VISIBLE
                tv.visibility = View.GONE
            } else {
                val packIdAtLaunch = activePackId
                uiScope.launch {
                    val remoteBmp = withContext(Dispatchers.IO) {
                        packRepository.loadGiftIconRemoteOrCache(gift)
                    }
                    val currentActive = if (currentStep in 1..4) selectedEarlyPackId else focusedLatePackId
                    if (remoteBmp != null && currentActive == packIdAtLaunch) {
                        iv.setImageBitmap(remoteBmp)
                        iv.visibility = View.VISIBLE
                        tv.visibility = View.GONE
                    }
                }
            }

            container.addView(cell)
        }
    }
}
