package com.limbus.giftoverlay

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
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

class RouteWizardActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SLOT_INDEX = "slot_index"
        const val EXTRA_ROUTE_NAME = "route_name"
        const val EXTRA_MAX_FLOOR = "max_floor"
    }

    private lateinit var binding: ActivityRouteWizardBinding
    private lateinit var packRepository: PackRepository
    private lateinit var routeRepository: RoutePresetRepository

    private var slotIndex: Int = 0
    private var routeName: String = ""
    private var maxFloor: Int = 15
    private var currentFloor: Int = 1

    // 층별 임시 저장 맵: floor -> FloorPlan
    private val draftPlans = mutableMapOf<Int, FloorPlan>()
    private var selectedPackId: String? = null
    private val selectedGiftIds = linkedSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRouteWizardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        packRepository = PackRepository(this).also { it.ensureDefaultFilesAndLoad() }
        routeRepository = RoutePresetRepository(this)

        slotIndex = intent.getIntExtra(EXTRA_SLOT_INDEX, 0)
        routeName = intent.getStringExtra(EXTRA_ROUTE_NAME).orEmpty().ifBlank { "루트 ${slotIndex + 1}" }
        maxFloor = 15

        // 기존 슬롯에 저장된 데이터가 있으면 층별 초안으로 불러오기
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
            // 스킵 시 현재 층의 선택은 기록하지 않고 다음 층으로 이동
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
                // 최대층 완료: 슬롯에 최종 저장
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

        // 버튼 표시 규칙 (1층: 이전층 없음 / 중간층: 4개 모두 / 최대층: 취소·이전층·완료)
        val isFirst = currentFloor == 1
        val isLast = currentFloor == maxFloor
        binding.btnWizardPrev.visibility = if (isFirst) View.GONE else View.VISIBLE
        binding.btnWizardSkip.visibility = if (isLast) View.GONE else View.VISIBLE
        binding.btnWizardNext.text = if (isLast) "완료" else "다음 층"

        renderPackList()
        renderGiftIcons()
    }

    private fun renderPackList() {
        val container = binding.layoutPackList
        container.removeAllViews()

        val floorPacks = packRepository.getAllPacks().filter { it.floors.contains(currentFloor) }
        for (pack in floorPacks) {
            val isSelected = pack.packId == selectedPackId
            val item = TextView(this).apply {
                text = pack.packName
                textSize = 14.5f
                setTextColor(if (isSelected) Color.parseColor("#FFF6E5") else Color.parseColor("#DFC8A2"))
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
                background = GradientDrawable().apply {
                    setColor(if (isSelected) Color.parseColor("#8A1C21") else Color.parseColor("#CC1D1614"))
                    setStroke(
                        dp(1),
                        if (isSelected) Color.parseColor("#E6C07B") else Color.parseColor("#558C6B3B")
                    )
                    cornerRadius = dp(4).toFloat()
                }
                setOnClickListener {
                    if (selectedPackId == pack.packId) {
                        // 2번 터치 시 선택 해제
                        selectedPackId = null
                        selectedGiftIds.clear()
                    } else {
                        selectedPackId = pack.packId
                        selectedGiftIds.clear()
                    }
                    renderPackList()
                    renderGiftIcons()
                }
            }
            container.addView(item)
        }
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
