package com.andrewjsohn.malpan.ui

import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Pain.Spot
import com.andrewjsohn.malpan.data.Pain.Zone
import com.andrewjsohn.malpan.gaze.LookItem

/**
 * The pain board in big boxes, for a helper pointing for him: first what he feels ([feelings]), then "where": a few regions (his own lines, head,
 * chest, arms, legs, back), each a box; a region opens into its places, split evenly into the boxes and narrowed
 * down box by box like the letters. Sides are explicit (오른쪽 목, 왼쪽 목) and, facing him, his right comes first.
 */
object PainBig {
    /** What a box on the board stands for (the [LookItem.data] of its item). */
    sealed interface Box {
        /** A region: opens into [children]. [headCrop]: its places are drawn on the head close-up. */
        class Region(
            val ko: String, val en: String, val view: Pain.BodyView, val zones: Set<Zone>, val headCrop: Boolean,
            val children: List<LookItem>, val device: Pain.Device? = null,
        ) : Box

        /** A place on his body, or one of his lines: choosing it goes on to how much. */
        class Place(val where: Pain.Where, val headCrop: Boolean = false) : Box

        /** The full list of tubes and lines (the lines pages). */
        data object AllLines : Box

        /** What he feels (아파요, 불편해요, 저려요, 간지러워요): chosen first, then where. */
        class Feeling(val feeling: Pain.Feeling) : Box
    }

    /** The first screen of the big-box flow: the four feelings, each a box. */
    fun feelings(): List<LookItem> = Pain.Feeling.entries.map {
        LookItem("feel:${it.name}", it.ko, it.en, LookItem.Kind.PLACE, 1f, data = Box.Feeling(it))
    }

    private fun place(spot: Spot, side: Side? = null, head: Boolean = false): LookItem {
        val p = Pain.Place(spot, side)
        return LookItem("spot:${spot.name}" + (side?.let { ":${it.name}" } ?: ""), p.ko, p.enKey, LookItem.Kind.PLACE, 1f, data = Box.Place(Pain.Where.Body(p), head))
    }

    fun line(d: Pain.Device): LookItem =
        LookItem("dev:${d.kind.name}:${d.side?.name ?: "NONE"}", d.ko, d.enKey, LookItem.Kind.PLACE, 1f, data = Box.Place(Pain.Where.AtDevice(d)))

    private fun region(id: String, ko: String, en: String, view: Pain.BodyView, zones: Set<Zone>, children: List<LookItem>, head: Boolean = false, device: Pain.Device? = null) =
        LookItem("region:$id", ko, en, LookItem.Kind.PLACE, 1f, data = Box.Region(ko, en, view, zones, head, children, device))

    val allLines = LookItem("region:lines", "관·줄 전체", "all tubes & lines", LookItem.Kind.PLACE, 1f, data = Box.AllLines)

    /**
     * The regions, in order. [devices] are his own lines: one is a box of its own (one press), several share a
     * "내 관·줄" box. The full list of lines comes first when he has none, and last if there is room ([boxes]).
     * [mirror]: the body is drawn as in a mirror, so his left comes first on the front.
     */
    fun regions(devices: List<Pain.Device>, mirror: Boolean, boxes: Int): List<LookItem> {
        val a = if (mirror) Side.LEFT else Side.RIGHT // his side on the screen's left, facing him
        val b = a.other()
        val head = region(
            "head", "머리·얼굴·목", "head, face, neck", Pain.BodyView.FRONT,
            setOf(Zone.HEAD, Zone.NECK_R, Zone.NECK_L, Zone.THROAT),
            listOf(
                // With 6 boxes: the neck, the back of the head and neck, eyes, ears, forehead and nose, mouth.
                place(Spot.NECK_SIDE, a, true), place(Spot.THROAT, head = true), place(Spot.NECK_SIDE, b, true),
                place(Spot.NAPE, head = true), place(Spot.OCCIPUT, head = true), place(Spot.HEAD_WHOLE, head = true),
                place(Spot.EYE, a, true), place(Spot.EYE, b, true),
                place(Spot.EAR, a, true), place(Spot.EAR, b, true),
                place(Spot.FOREHEAD, head = true), place(Spot.NOSE, head = true),
                place(Spot.MOUTH, head = true), place(Spot.MOUTH_INSIDE, head = true),
            ),
            head = false,
        )
        val front = region(
            "front", "가슴·배·어깨", "chest, belly, shoulders", Pain.BodyView.FRONT,
            setOf(Zone.SHOULDER_R, Zone.SHOULDER_L, Zone.CHEST, Zone.BELLY),
            listOf(place(Spot.SHOULDER, a), place(Spot.CHEST), place(Spot.SHOULDER, b), place(Spot.BELLY), place(Spot.WHOLE)),
        )
        val arms = region(
            "arms", "팔·손", "arms, hands", Pain.BodyView.FRONT, setOf(Zone.ARM_R, Zone.ARM_L, Zone.HAND_R, Zone.HAND_L),
            listOf(place(Spot.ARM_HAND, a), place(Spot.ARM_HAND, b)),
        )
        val legs = region(
            "legs", "다리·발", "legs, feet", Pain.BodyView.FRONT, setOf(Zone.LEG_R, Zone.LEG_L, Zone.FOOT_R, Zone.FOOT_L),
            listOf(place(Spot.LEG_FOOT, a), place(Spot.LEG_FOOT, b)),
        )
        // From behind, his left is on the screen's left.
        val l = Side.LEFT
        val r = Side.RIGHT
        val back = region(
            "back", "등·허리·엉덩이", "back, hips", Pain.BodyView.BACK,
            setOf(Zone.UPBACK_R, Zone.UPBACK_MID, Zone.UPBACK_L, Zone.LOWBACK_R, Zone.LOWBACK_MID, Zone.LOWBACK_L, Zone.BUTTOCK_R, Zone.BUTTOCK_L, Zone.SACRUM),
            listOf(
                place(Spot.UPPER_BACK, l), place(Spot.UPPER_BACK, r),
                place(Spot.LOW_BACK, l), place(Spot.LOW_BACK, r),
                place(Spot.UPPER_BACK), place(Spot.LOW_BACK),
                place(Spot.BUTTOCK, l), place(Spot.BUTTOCK, r),
                place(Spot.TAILBONE), place(Spot.REPOSITION),
                place(Spot.HEEL, l), place(Spot.HEEL, r),
            ),
        )
        // Every region is a box of its own (never two in one box, so his own line stays one press): with fewer boxes,
        // arms and legs share a region (5 boxes), then the chest and the back too (4 boxes).
        val limbs = region(
            "limbs", "팔·다리", "arms, legs", Pain.BodyView.FRONT, arms.zones() + legs.zones(),
            regionOf(arms)!!.children + regionOf(legs)!!.children,
        )
        val trunk = region(
            "trunk", "몸통 (앞·뒤)", "chest, belly, back", Pain.BodyView.FRONT, front.zones() + back.zones(),
            listOf(front, back),
        )
        val first = if (devices.isEmpty()) allLines else if (devices.size == 1) line(devices[0]) else region(
            "own", "내 관·줄", "his tubes & lines", Pain.BodyView.FRONT, devices.flatMap { it.zones() }.toSet(),
            devices.map(::line) + allLines, device = devices[0],
        )
        val body = when {
            boxes >= 6 -> listOf(head, front, arms, legs, back)
            boxes == 5 -> listOf(head, front, limbs, back)
            else -> listOf(head, trunk, limbs)
        }
        val extra = if (devices.isNotEmpty() && body.size + 2 <= boxes) listOf(allLines) else emptyList()
        return listOf(first) + body + extra
    }

    private fun LookItem.zones(): Set<Zone> = regionOf(this)!!.zones

    /** The region an item belongs to, if it is a region. */
    fun regionOf(item: LookItem): Box.Region? = item.data as? Box.Region
}
