package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.DoseAnswer
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.TakingProgress
import org.junit.Assert.*
import org.junit.Test

class TakingProgressTest {
    private val first = Medication(id = "required-1", sortOrder = 10)
    private val second = Medication(id = "required-2", sortOrder = 20)
    private val a = Medication(id = "prn-a", isConditional = true, sortOrder = 1)
    private val b = Medication(id = "prn-b", isConditional = true, sortOrder = 2)
    private val c = Medication(id = "prn-c", isConditional = true, sortOrder = 3)
    private val queue = TakingProgress.ordered(listOf(c, second, b, first, a))

    @Test fun completionListOnlyContainsTakenMedicinesFromTheFinishedQueue() {
        val morning = first.copy(slots = listOf("morning"))
        val evening = second.copy(slots = listOf("evening"))
        val asNeeded = a.copy(slots = listOf("morning", "evening"))
        val skipped = b.copy(slots = listOf("evening"))
        val eveningQueue = TakingProgress.queueForSlot(
            listOf(skipped, morning, asNeeded, evening), "evening", "morning", "2026-12-14"
        )
        val progress = TakingProgress(taken = setOf(morning.id, asNeeded.id, evening.id))
        val result = requireNotNull(progress.finishReview(eveningQueue, setOf(skipped.id)))
        assertEquals(listOf(evening, asNeeded), result.takenFrom(eveningQueue))
    }

    @Test fun completionListExcludesCorrectedDosesAndDoesNotInventAnOptionalDose() {
        val optional = listOf(a, b)
        val progress = TakingProgress().answer(a, DoseAnswer.TAKEN).answer(a, DoseAnswer.PENDING)
        val result = requireNotNull(progress.finishReview(optional, setOf(a.id, b.id)))
        assertTrue(result.takenFrom(optional).isEmpty())
    }

    @Test fun requiredFirstEvenWhenSortOrdersOverlapOrListIsUnsorted() {
        assertEquals(listOf(first, second, a, b, c), queue)
        assertEquals(1, TakingProgress().nextIndex(listOf(a, first)))
        assertEquals(0, TakingProgress().answer(second, DoseAnswer.TAKEN).nextIndex(queue))
    }

    @Test fun eachOptionalNeedsItsOwnAnswerAndOnlyTakenGetsChecked() {
        var p = TakingProgress().answer(first, DoseAnswer.TAKEN).answer(second, DoseAnswer.TAKEN)
        assertFalse(p.isComplete(queue))
        assertEquals(2, p.nextIndex(queue))
        p = p.answer(a, DoseAnswer.TAKEN)
        assertEquals(3, p.nextIndex(queue))
        p = p.answer(b, DoseAnswer.NOT_NEEDED)
        assertEquals(4, TakingProgress(p.taken, p.skipped).nextIndex(queue))
        assertFalse(p.isComplete(queue))
        p = p.answer(c, DoseAnswer.TAKEN)
        assertNull(p.nextIndex(queue))
        assertTrue(p.isComplete(queue))
        assertEquals(setOf(first.id, second.id, a.id, c.id), p.taken)
        assertEquals(setOf(b.id), p.skipped)
    }

    @Test fun earlierListAnswersAreRespectedAndCanBeChanged() {
        val p = TakingProgress().answer(b, DoseAnswer.TAKEN).answer(a, DoseAnswer.NOT_NEEDED)
        assertEquals(0, p.nextIndex(queue))
        assertEquals(2, p.nextIndex(listOf(a, b, c)))
        assertTrue(p.answer(a, DoseAnswer.TAKEN).skipped.isEmpty())
        assertEquals(0, p.answer(a, DoseAnswer.PENDING).nextIndex(listOf(a, b, c)))
    }

    @Test fun optionalReviewNeedsEveryRequiredMedicineEvenWhenTakenOutOfOrder() {
        val partial = TakingProgress().answer(second, DoseAnswer.TAKEN).answer(a, DoseAnswer.TAKEN)
        assertFalse(TakingProgress().canReviewOptional(queue))
        assertFalse(partial.canReviewOptional(queue))
        val skippedRequired = TakingProgress(partial.taken, setOf(first.id))
        assertTrue(skippedRequired.canReviewOptional(queue))
        val ready = partial.answer(first, DoseAnswer.TAKEN)
        assertTrue(ready.canReviewOptional(queue))
        assertTrue(TakingProgress(ready.taken, ready.skipped).canReviewOptional(queue))
        assertFalse(ready.answer(second, DoseAnswer.PENDING).canReviewOptional(queue))
        assertFalse(ready.canReviewOptional(queue + Medication(id = "new-required")))
    }

    @Test fun optionalReviewOpensDirectlyForOptionalOnlySlotsAndNeverForRequiredOnlySlots() {
        val progress = TakingProgress().answer(first, DoseAnswer.TAKEN)
        assertTrue(progress.canReviewOptional(listOf(a, b)))
        assertFalse(progress.canReviewOptional(listOf(first)))
        assertFalse(progress.canReviewOptional(emptyList()))
    }

    @Test fun confirmingOptionalDecisionsNeverChecksOrDismissesRequiredDoses() {
        val p = TakingProgress().answer(b, DoseAnswer.TAKEN)
            .confirmNotNeeded(queue, queue.map { it.id }.toSet())
        assertEquals(setOf(b.id), p.taken)
        assertEquals(setOf(a.id, c.id), p.skipped)
        assertEquals(0, p.nextIndex(queue))
        assertFalse(p.isComplete(queue))
        assertTrue(p.answer(first, DoseAnswer.TAKEN).answer(second, DoseAnswer.TAKEN).isComplete(queue))
    }

    @Test fun reviewOnlyConfirmsDisplayedDosesStillOptionalInThisSlot() {
        val before = TakingProgress().answer(a, DoseAnswer.TAKEN)
        val reviewed = setOf(a.id, b.id, c.id, "removed")
        val added = Medication(id = "new", isConditional = true)
        val changed = listOf(a, b.copy(isConditional = false), c, added)
        val after = before.confirmNotNeeded(changed, reviewed)
        assertEquals(setOf(c.id), after.skipped)
        assertEquals(before.taken, after.taken)
        assertTrue(after.isPending(added))
        assertEquals(1, after.nextIndex(changed))
        assertEquals(after, after.confirmNotNeeded(changed, reviewed))
    }

    @Test fun closingAndReopeningRetainsUnansweredOptionsUntilExplicitConfirmation() {
        val saved = TakingProgress().answer(first, DoseAnswer.TAKEN)
            .answer(second, DoseAnswer.TAKEN).answer(b, DoseAnswer.TAKEN)
        val reopened = TakingProgress(saved.taken, saved.skipped)
        assertEquals(listOf(a, c), queue.filter { reopened.isPending(it) })
        assertFalse(reopened.isComplete(queue))
        val done = reopened.confirmNotNeeded(queue, setOf(a.id, c.id))
        assertTrue(done.isComplete(queue))
        assertEquals(setOf(first.id, second.id, b.id), done.taken)
        assertEquals(3, done.answer(b, DoseAnswer.PENDING).nextIndex(queue))
    }

    @Test fun optionalOnlyReviewCanFinishWithoutAnyTakenRecord() {
        val options = listOf(a, b, c)
        val p = TakingProgress().confirmNotNeeded(options, options.map { it.id }.toSet())
        assertNull(p.nextIndex(options))
        assertTrue(p.taken.isEmpty())
        assertFalse(p.isComplete(options))
        assertTrue(p.answer(b, DoseAnswer.TAKEN).isComplete(options))
    }

    @Test fun optionalCanBeAnsweredBeforeRequiredAndNavigationWrapsAround() {
        val p = TakingProgress().answer(b, DoseAnswer.TAKEN)
        assertEquals(4, p.nextPendingAfter(queue, b.id))
        assertEquals(0, p.nextPendingAfter(queue, c.id))
        assertEquals(0, p.nextIndex(queue))
        assertFalse(p.isComplete(queue))
    }

    @Test fun optionalChecklistCanFinishWithAllSomeOrNoBoxesChecked() {
        val options = listOf(a, b, c)
        for (mask in 0..7) {
            val checked = options.filterIndexed { i, _ -> (mask and (1 shl i)) != 0 }
            val unchecked = (options - checked.toSet()).map { it.id }.toSet()
            val p = checked.fold(TakingProgress()) { state, med -> state.answer(med, DoseAnswer.TAKEN) }
            assertTrue(p.skipped.isEmpty())
            val result = requireNotNull(p.finishReview(options, unchecked))
            assertEquals(checked.map { it.id }.toSet(), result.taken)
            assertEquals(unchecked, result.skipped)
            assertEquals(checked.isNotEmpty(), result.isComplete(options))
            assertEquals(result, result.finishReview(options, emptySet()))
        }
    }

    @Test fun finishRequiresEveryRequiredDoseAndCannotSilentlyResolveNewItems() {
        val p = TakingProgress().answer(first, DoseAnswer.TAKEN)
        assertNull(p.finishReview(queue, queue.map { it.id }.toSet()))
        assertNull(p.finishReview(listOf(first, a, b), setOf(a.id)))
        assertNull(p.finishReview(emptyList(), emptySet()))
        assertNull(p.finishReview(listOf(first, a.copy(isConditional = false)), setOf(a.id)))
        assertEquals(p, p.finishReview(listOf(first), emptySet()))
    }

    @Test fun singleOptionalBoxOnlyBecomesNotNeededOnFinish() {
        val p = TakingProgress().answer(first, DoseAnswer.TAKEN)
        val meds = listOf(first, a)
        assertTrue(p.isPending(a))
        val result = requireNotNull(p.finishReview(meds, setOf(a.id)))
        assertTrue(result.isComplete(meds))
        assertEquals(setOf(first.id), result.taken)
        assertEquals(setOf(a.id), result.skipped)
        assertEquals(p, result.answer(a, DoseAnswer.PENDING))
    }

    @Test fun unmarkReopensTheSpecificDose() {
        val done = queue.fold(TakingProgress()) { p, med -> p.answer(med, DoseAnswer.TAKEN) }
        assertTrue(done.isComplete(queue))
        assertEquals(done, done.answer(b, DoseAnswer.NOT_NEEDED))
        val undone = done.answer(b, DoseAnswer.PENDING)
        assertFalse(undone.isComplete(queue))
        assertEquals(3, undone.nextIndex(queue))
        assertEquals(done, undone.answer(b, DoseAnswer.TAKEN))
    }

    @Test fun noFalseTakenForOnlySkipsOrEmptyQueue() {
        val p = TakingProgress().answer(a, DoseAnswer.NOT_NEEDED)
        assertNull(p.nextIndex(listOf(a)))
        assertFalse(p.isComplete(listOf(a)))
        assertFalse(p.isComplete(emptyList()))
        assertFalse(p.answer(first, DoseAnswer.NOT_NEEDED).isComplete(listOf(first, a)))
        assertTrue(p.answer(first, DoseAnswer.TAKEN).isComplete(listOf(first, a)))
        assertFalse(p.answer(first, DoseAnswer.TAKEN).isComplete(listOf(a)))
    }

    @Test fun singleDoseSkipPersistsAcrossScheduleChangeAndClearsWhenTaken() {
        val p = TakingProgress().answer(a, DoseAnswer.NOT_NEEDED)
        val changed = a.copy(isConditional = false)
        assertFalse(p.isPending(changed))
        assertNull(p.nextIndex(listOf(changed)))
        assertEquals(0, p.nextIndex(listOf(b, changed)))
        assertTrue(p.answer(changed, DoseAnswer.TAKEN).skipped.isEmpty())
    }

    @Test fun queueExcludesOtherSlotsPausedAndOffCycleMeds() {
        val legacy = first.copy(slots = emptyList())
        val noon = b.copy(slots = listOf("noon"))
        val monday = "2026-12-14"
        val paused = second.pauseForDay(monday)
        val tuesdayOnly = c.copy(weekdays = listOf(2))
        val meds = listOf(a, noon, legacy, paused, tuesdayOnly)
        assertEquals(listOf(legacy, a), TakingProgress.queueForSlot(meds, "morning", "morning", monday))
        assertEquals(listOf(noon), TakingProgress.queueForSlot(meds, "noon", "morning", monday))
        assertEquals(listOf(legacy, paused, a, tuesdayOnly), TakingProgress.queueForSlot(
            meds, "morning", "morning", "2026-12-15"
        ))
    }

    @Test fun requiredDoseCanBeSkippedForSingleSlotWithoutAutoSkippingOnReviewFinish() {
        val doseOnly = TakingProgress().answer(first, DoseAnswer.NOT_NEEDED)
        assertEquals(setOf(first.id), doseOnly.skipped)
        assertTrue(doseOnly.taken.isEmpty())
        assertEquals(1, doseOnly.nextIndex(listOf(first, second)))

        val allHandled = doseOnly.answer(second, DoseAnswer.TAKEN)
        assertTrue(allHandled.isComplete(listOf(first, second)))

        // 恢复待服可重新进入队列。
        assertEquals(0, doseOnly.answer(first, DoseAnswer.PENDING).nextIndex(listOf(first, second)))

        // 核对按需药结束时的 confirmNotNeeded 绝不会自动跳过未勾选的必吃药。
        val reviewed = TakingProgress().confirmNotNeeded(listOf(first, a), setOf(first.id, a.id))
        assertEquals(setOf(a.id), reviewed.skipped)
        assertTrue(reviewed.isPending(first))
    }
}
