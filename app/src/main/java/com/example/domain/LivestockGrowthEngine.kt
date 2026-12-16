package com.example.domain

import com.example.data.db.AnimalEntity
import kotlin.math.abs

data class AnimalEvaluation(
    val animal: AnimalEntity,
    val shouldPersist: Boolean,
    val becameReady: Boolean,
)

/**
 * Pure deterministic evaluator advancing animal egg/milk production and pond-fish growth strictly
 * across elapsed fed in-game minutes. Mirrors [CropGrowthEngine]: unfed intervals pause growth
 * cleanly without ever harming or killing animals or fish.
 */
object LivestockGrowthEngine {
    private const val MIN_PROGRESS_PERSIST_DELTA = 1.0

    fun evaluateAnimal(
        animal: AnimalEntity,
        nowGameMinute: Double,
    ): AnimalEvaluation {
        val safeNow = if (nowGameMinute.isFinite() && nowGameMinute >= 0.0) nowGameMinute else 0.0
        val def = HomesteadCatalog.animalFor(animal.animalType)
        val evalFrom = when {
            animal.lastEvaluatedGameMinute > 0.0 -> animal.lastEvaluatedGameMinute.coerceAtMost(safeNow)
            animal.lastFedGameMinute > 0.0 -> animal.lastFedGameMinute.coerceAtMost(safeNow)
            else -> safeNow
        }
        val dt = (safeNow - evalFrom).coerceAtLeast(0.0)

        var newProgress = animal.progressMinutes.coerceIn(0.0, def.cycleMinutes)
        var newReady = animal.productionReady
        var newLastProduced = animal.lastProducedGameMinute

        if (!newReady && dt > 0.0) {
            val fedEnd = minOf(safeNow, animal.fedUntilGameMinute)
            val fedSpan = (fedEnd - evalFrom).coerceAtLeast(0.0)
            newProgress = (newProgress + fedSpan).coerceIn(0.0, def.cycleMinutes)
            if (newProgress >= def.cycleMinutes - 1e-4) {
                newProgress = def.cycleMinutes
                newReady = true
                newLastProduced = fedEnd
            }
        }

        val remainingFed = (animal.fedUntilGameMinute - safeNow).coerceAtLeast(0.0)
        val newFeedStatus = ((remainingFed / LivestockBalance.FEED_DURATION_MINUTES) * 100.0)
            .toInt()
            .coerceIn(0, 100)

        val stateChanged =
            newReady != animal.productionReady ||
                abs(newFeedStatus - animal.feedStatus) >= 1 ||
                abs(newProgress - animal.progressMinutes) >= MIN_PROGRESS_PERSIST_DELTA ||
                (animal.lastEvaluatedGameMinute <= 0.0 && safeNow > 0.0)

        val updated = if (stateChanged) {
            animal.copy(
                healthCondition = 100,
                feedStatus = newFeedStatus,
                progressMinutes = newProgress,
                productionReady = newReady,
                lastProducedGameMinute = newLastProduced,
                lastEvaluatedGameMinute = safeNow,
            )
        } else {
            animal
        }

        return AnimalEvaluation(
            animal = updated,
            shouldPersist = stateChanged,
            becameReady = !animal.productionReady && newReady,
        )
    }

    fun isFed(animal: AnimalEntity, nowGameMinute: Double): Boolean =
        nowGameMinute < animal.fedUntilGameMinute

    fun remainingFedMinutes(animal: AnimalEntity, nowGameMinute: Double): Double =
        (animal.fedUntilGameMinute - nowGameMinute).coerceAtLeast(0.0)

    fun canFeed(animal: AnimalEntity, nowGameMinute: Double): Boolean =
        !animal.productionReady &&
            remainingFedMinutes(animal, nowGameMinute) <= LivestockBalance.FEED_REFILL_THRESHOLD_MINUTES

    fun progressFraction(animal: AnimalEntity): Float {
        if (animal.productionReady) return 1f
        val cycle = HomesteadCatalog.animalFor(animal.animalType).cycleMinutes
        if (cycle <= 0.0) return 1f
        return (animal.progressMinutes / cycle).toFloat().coerceIn(0f, 1f)
    }

    fun remainingCycleMinutes(animal: AnimalEntity): Double {
        if (animal.productionReady) return 0.0
        val cycle = HomesteadCatalog.animalFor(animal.animalType).cycleMinutes
        return (cycle - animal.progressMinutes).coerceAtLeast(0.0)
    }
}
