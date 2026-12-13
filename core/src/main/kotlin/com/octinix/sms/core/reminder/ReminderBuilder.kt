package com.octinix.sms.core.reminder

import com.octinix.sms.core.finance.FinanceInput
import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderDirectory
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class ReminderKind { BILL, TRAIN, DELIVERY, PLAN_EXPIRY, FASTAG_LOW }
enum class ReminderStatus { UPCOMING, DUE_TODAY, OVERDUE, PAID, DONE }

data class Reminder(
    val key: String,
    val kind: ReminderKind,
    val issuer: String,
    val status: ReminderStatus,
    val dueDate: LocalDate?,
    val overdueDays: Int,
    val bill: Bill? = null,
    val train: TrainTicket? = null,
    val delivery: Delivery? = null,
    val expiry: PlanExpiry? = null,
    val fastag: FastagEvent? = null,
    val payLink: String? = null,
    val paidAmount: BigDecimal? = null,
    val paidUid: Long? = null,
    val sourceUids: List<Long>,
    val alerts: List<Long>,
    val lastUpdated: Long,
)

object ReminderBuilder {
    const val LOW_FASTAG_BALANCE = 200

    private val linkCategories = setOf(
        SenderCategory.BANK, SenderCategory.CARD, SenderCategory.FINANCE, SenderCategory.TELECOM, SenderCategory.UTILITY,
    )
    private val noBillCategories = setOf(SenderCategory.SHOPPING, SenderCategory.DELIVERY, SenderCategory.TRAVEL)
    private val open = setOf(ReminderStatus.UPCOMING, ReminderStatus.DUE_TODAY, ReminderStatus.OVERDUE)

    /** A parsed message with its sender context. */
    private class Hit<T>(val msg: FinanceInput, val issuer: String, val category: SenderCategory?, val date: LocalDate, val value: T)

    private class Cycle(val issuer: String, val category: SenderCategory?, val due: LocalDate?) {
        val hits = mutableListOf<Hit<Bill>>() // oldest first
        var paid: Hit<PaymentReceived>? = null
        val first get() = hits.first().msg.date
        val ref: String? get() = hits.firstNotNullOfOrNull { it.value.ref }
        val kind: BillKind get() = hits.last().value.kind
        val group get() = "$issuer|${ref ?: kind.name}"
    }

    private val cardOrLoanWord = Regex("credit card|card ending|\\bemi\\b|\\bloan\\b", RegexOption.IGNORE_CASE)
    private val billWord = Regex("statement|total due|min(?:imum)?\\.? ?(?:amount |amt )?due|amount due|due date|emi due", RegexOption.IGNORE_CASE)

    private fun isPersonal(key: String): Boolean = key.startsWith("+") || key.count { it.isDigit() } >= 10 && key.all { it.isDigit() || it == ' ' || it == '-' }

    fun build(messages: List<FinanceInput>, directory: SenderDirectory, now: Long, zone: ZoneId): List<Reminder> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val bills = mutableListOf<Hit<Bill>>()
        val payments = mutableListOf<Hit<PaymentReceived>>()
        val trains = mutableListOf<Hit<TrainTicket>>()
        val deliveries = mutableListOf<Hit<Delivery>>()
        val expiries = mutableListOf<Hit<PlanExpiry>>()
        val fastags = mutableListOf<Hit<FastagEvent>>()

        for (m in messages.sortedWith(compareBy<FinanceInput> { it.date }.thenBy { it.uid })) {
            if (isPersonal(m.senderKey)) continue
            val entry = directory.lookup(m.senderKey)
            val issuer = entry?.name ?: m.senderName
            val cat = entry?.category
            val date = Instant.ofEpochMilli(m.date).atZone(zone).toLocalDate()
            fun <T> hit(v: T) = Hit(m, issuer, cat, date, v)
            val noMoney = cat in noBillCategories && !(cardOrLoanWord.containsMatchIn(m.body) && billWord.containsMatchIn(m.body))
            if (!noMoney) PaymentParser.parse(m.body)?.let { payments += hit(it); continue }
            FastagParser.parse(m.body)?.let { fastags += hit(it); continue }
            TrainParser.parse(m.body)?.let { trains += hit(it); continue }
            if (!noMoney) BillParser.parse(m.body, cat)?.let { bills += hit(it); continue }
            ExpiryParser.parse(m.body, date)?.let { expiries += hit(it); continue }
            DeliveryParser.parse(m.body, date)?.let { deliveries += hit(it); continue }
        }

        val out = mutableListOf<Reminder>()
        out += billReminders(bills, payments, today, now, zone)
        out += trainReminders(trains, today, now, zone)
        out += deliveryReminders(deliveries, today, now)
        out += expiryReminders(expiries, today, now, zone)
        out += fastagReminders(fastags)

        val (openOnes, closed) = out.partition { it.status in open }
        return openOnes.sortedWith(compareBy<Reminder, LocalDate?>(nullsLast()) { it.dueDate }.thenByDescending { it.lastUpdated }.thenBy { it.key }) +
            closed.sortedWith(compareByDescending<Reminder> { it.lastUpdated }.thenBy { it.key })
    }

    private fun <T> List<Hit<T>>.oldestFirst(): List<Hit<T>> = sortedWith(compareBy<Hit<T>>({ it.msg.date }, { it.msg.uid }))
    private fun <T> List<Hit<T>>.newestFirst(): List<Hit<T>> = oldestFirst().asReversed()

    private fun at9(date: LocalDate, zone: ZoneId): Long = date.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli()

    private fun alertsAfter(times: List<Long>, now: Long, status: ReminderStatus): List<Long> =
        if (status in open) times.filter { it > now }.sorted() else emptyList()

    private fun statusFor(due: LocalDate?, overdue: Boolean, today: LocalDate): Pair<ReminderStatus, Int> = when {
        due == null -> (if (overdue) ReminderStatus.OVERDUE else ReminderStatus.UPCOMING) to 0
        due.isAfter(today) -> ReminderStatus.UPCOMING to 0
        due == today -> ReminderStatus.DUE_TODAY to 0
        else -> ReminderStatus.OVERDUE to ChronoUnit.DAYS.between(due, today).toInt()
    }

    private fun refsCompatible(a: String?, b: String?): Boolean =
        a == null || b == null || a.endsWith(b) || b.endsWith(a)

    // ---- bills ----

    private fun dueOf(h: Hit<Bill>): LocalDate? = h.value.dueDate ?: h.value.dueInDays?.let { h.date.plusDays(it.toLong()) }

    /** A cycle still worth attaching a new message to: due soon or recently, or quiet for under 45 days when it has no date. */
    private fun recent(c: Cycle, on: LocalDate): Boolean {
        val due = c.due
        return if (due != null) !on.isBefore(due.minusDays(60)) && !on.isAfter(due.plusDays(45))
        else ChronoUnit.DAYS.between(c.hits.last().date, on) in 0..45
    }

    /**
     * The cycles a message may join. A message with a ref only joins cycles of that ref, or the one open ref-less cycle of its
     * kind. A ref-less message joins the one open card (same kind) when exactly one is open, and otherwise only ref-less cycles.
     */
    private fun poolFor(h: Hit<Bill>, mine: List<Cycle>): List<Cycle> {
        val ref = h.value.ref
        val kind = h.value.kind
        if (ref != null) {
            val exact = mine.filter { it.ref == ref }
            if (exact.isNotEmpty()) return exact
            return mine.filter { it.ref == null && it.kind == kind && recent(it, h.date) }.takeIf { it.size == 1 } ?: emptyList()
        }
        val open = mine.filter { it.kind == kind && recent(it, h.date) }
        val refs = open.map { it.ref }.distinct()
        return if (refs.size == 1) mine.filter { it.ref == refs[0] && it.kind == kind } else mine.filter { it.ref == null && it.kind == kind }
    }

    private fun billReminders(
        bills: List<Hit<Bill>>, payments: List<Hit<PaymentReceived>>, today: LocalDate, now: Long, zone: ZoneId,
    ): List<Reminder> {
        val cycles = mutableListOf<Cycle>()
        for ((_, hits) in bills.groupBy { it.issuer }) {
            val mine = mutableListOf<Cycle>()
            for (h in hits.oldestFirst()) {
                val due = dueOf(h)
                val derived = h.value.dueDate == null
                val pool = poolFor(h, mine)
                val target = if (due != null) {
                    pool.firstOrNull { c -> c.due != null && (if (derived) Math.abs(ChronoUnit.DAYS.between(c.due, due)) <= 1 else c.due == due) }
                } else {
                    pool.filter { ChronoUnit.DAYS.between(it.hits.first().date, h.date) in 0..40 }.maxWithOrNull(compareBy<Cycle> { it.first }.thenBy { it.hits.first().msg.uid })
                } ?: Cycle(h.issuer, h.category, due).also { mine += it }
                target.hits += h
            }
            cycles += mine
        }

        for (p in payments.oldestFirst()) {
            val match = cycles.filter { c ->
                c.issuer == p.issuer &&
                    refsCompatible(c.hits.last().value.ref ?: c.hits.firstNotNullOfOrNull { it.value.ref }, p.value.ref) &&
                    p.msg.date > c.first &&
                    p.date <= (c.due ?: c.hits.first().date).plusDays(45)
            }.maxWithOrNull(compareBy<Cycle> { it.first }.thenBy { it.hits.first().msg.uid })
            match?.paid = p
        }

        return cycles.map { c ->
            val newest = c.hits.newestFirst()
            fun <T : Any> pick(f: (Bill) -> T?): T? = newest.firstNotNullOfOrNull { f(it.value) }
            val bill = Bill(
                kind = newest.first().value.kind,
                totalDue = pick { it.totalDue },
                minDue = pick { it.minDue },
                dueDate = c.due,
                disconnectDate = pick { it.disconnectDate },
                lateAmount = pick { it.lateAmount },
                ref = pick { it.ref },
                payLink = pick { it.payLink },
                autoPay = c.hits.any { it.value.autoPay },
                overdue = c.hits.any { it.value.overdue },
                dueInDays = null,
                statementReady = c.hits.any { it.value.statementReady },
            )
            val sameGroupNewer = cycles.any { o -> o !== c && o.group == c.group && o.first > c.first }
            val paid = c.paid
            val (status, overdueDays) = when {
                paid != null -> ReminderStatus.PAID to 0
                c.due != null && today.isAfter(c.due.plusDays(60)) &&
                    today.isAfter(newest.first().date.plusDays(60)) -> ReminderStatus.DONE to 0
                sameGroupNewer -> ReminderStatus.DONE to 0
                c.due == null && ChronoUnit.DAYS.between(newest.first().date, today) >= 45 -> ReminderStatus.DONE to 0
                else -> statusFor(c.due, bill.overdue, today)
            }
            val ref = bill.ref ?: bill.kind.name
            val key = "bill|${c.issuer}|$ref|" + (c.due?.toString() ?: "u${c.hits.first().msg.uid}")
            val alerts = c.due?.let { listOf(at9(it.minusDays(3), zone), at9(it, zone)) } ?: emptyList()
            Reminder(
                key = key, kind = ReminderKind.BILL, issuer = c.issuer, status = status, dueDate = c.due, overdueDays = overdueDays,
                bill = bill,
                payLink = bill.payLink?.takeIf { c.category in linkCategories },
                paidAmount = paid?.value?.amount, paidUid = paid?.msg?.uid,
                sourceUids = newest.map { it.msg.uid },
                alerts = alertsAfter(alerts, now, status),
                lastUpdated = maxOf(newest.first().msg.date, paid?.msg?.date ?: 0L),
            )
        }
    }

    // ---- trains ----

    private fun trainReminders(trains: List<Hit<TrainTicket>>, today: LocalDate, now: Long, zone: ZoneId): List<Reminder> =
        trains.groupBy { it.value.pnr }.map { (pnr, hits) ->
            val newest = hits.newestFirst()
            fun <T : Any> pick(f: (TrainTicket) -> T?): T? = newest.firstNotNullOfOrNull { f(it.value) }
            val t = TrainTicket(
                pnr = pnr,
                train = pick { it.train },
                date = pick { it.date },
                departure = pick { it.departure },
                from = pick { it.from },
                to = pick { it.to },
                travelClass = pick { it.travelClass },
                berths = newest.firstOrNull { it.value.berths.isNotEmpty() }?.value?.berths ?: emptyList(),
                status = newest.first().value.status,
            )
            val status = when {
                t.status == TrainStatus.CANCELLED -> ReminderStatus.DONE
                t.date != null && t.date.isBefore(today) -> ReminderStatus.DONE
                t.date == today -> ReminderStatus.DUE_TODAY
                else -> ReminderStatus.UPCOMING
            }
            val alerts = when {
                t.date == null -> emptyList()
                t.departure != null -> listOf(t.date.atTime(t.departure).atZone(zone).toInstant().toEpochMilli() - 3 * 3_600_000L)
                else -> listOf(at9(t.date.minusDays(1), zone))
            }
            Reminder(
                key = "train|$pnr", kind = ReminderKind.TRAIN, issuer = newest.first().issuer, status = status,
                dueDate = t.date, overdueDays = 0, train = t,
                sourceUids = newest.map { it.msg.uid }, alerts = alertsAfter(alerts, now, status),
                lastUpdated = newest.first().msg.date,
            )
        }

    // ---- deliveries ----

    private fun deliveryReminders(list: List<Hit<Delivery>>, today: LocalDate, now: Long): List<Reminder> =
        mergeTracking(list).groupBy { it.value.tracking?.let { t -> "t$t" } ?: it.value.item?.let { i -> "i$i" } ?: "u${it.msg.uid}" }
            .map { (id, hits) ->
                val newest = hits.newestFirst()
                fun <T : Any> pick(f: (Delivery) -> T?): T? = newest.firstNotNullOfOrNull { f(it.value) }
                val dv = Delivery(newest.first().value.status, pick { it.tracking }, pick { it.item }, pick { it.expected })
                val stale = newest.first().msg.date < now - 30L * 86_400_000L
                val status = when {
                    dv.status == DeliveryStatus.DELIVERED || dv.status == DeliveryStatus.PICKED_UP -> ReminderStatus.DONE
                    stale -> ReminderStatus.DONE
                    dv.expected == today -> ReminderStatus.DUE_TODAY
                    else -> ReminderStatus.UPCOMING
                }
                Reminder(
                    key = "delivery|$id", kind = ReminderKind.DELIVERY, issuer = newest.first().issuer, status = status,
                    dueDate = dv.expected, overdueDays = 0, delivery = dv,
                    sourceUids = newest.map { it.msg.uid }, alerts = emptyList(), lastUpdated = newest.first().msg.date,
                )
            }

    private fun mergeTracking(list: List<Hit<Delivery>>): List<Hit<Delivery>> {
        val byItem = list.oldestFirst().filter { it.value.item != null && it.value.tracking != null }
            .associate { it.value.item!! to it.value.tracking!! }
        return list.map { h ->
            val t = if (h.value.tracking == null) h.value.item?.let { byItem[it] } else null
            if (t == null) h else Hit(h.msg, h.issuer, h.category, h.date, h.value.copy(tracking = t))
        }
    }

    // ---- plan expiry ----

    private fun expiryReminders(list: List<Hit<PlanExpiry>>, today: LocalDate, now: Long, zone: ZoneId): List<Reminder> {
        val soleRef = list.groupBy { it.issuer to it.value.kind }.mapValues { (_, v) -> v.mapNotNull { it.value.ref }.distinct().singleOrNull() }
        return list.groupBy { "${it.issuer}|${it.value.ref ?: soleRef[it.issuer to it.value.kind] ?: it.value.kind.name}" }.map { (group, hits) ->
            val newest = hits.newestFirst()
            val e = newest.first().value.let { x -> x.copy(ref = x.ref ?: newest.firstNotNullOfOrNull { it.value.ref }) }
            val status = when {
                e.date.isBefore(today) -> ReminderStatus.DONE
                e.date == today -> ReminderStatus.DUE_TODAY
                else -> ReminderStatus.UPCOMING
            }
            Reminder(
                key = "expiry|$group", kind = ReminderKind.PLAN_EXPIRY, issuer = newest.first().issuer, status = status,
                dueDate = e.date, overdueDays = 0, expiry = e,
                sourceUids = newest.map { it.msg.uid },
                alerts = alertsAfter(listOf(at9(e.date.minusDays(3), zone), at9(e.date, zone)), now, status),
                lastUpdated = newest.first().msg.date,
            )
        }
    }

    // ---- fastag ----

    private fun fastagReminders(list: List<Hit<FastagEvent>>): List<Reminder> =
        list.groupBy { it.issuer }.mapNotNull { (issuer, hits) ->
            val sorted = hits.oldestFirst()
            val latest = sorted.lastOrNull { it.value.balance != null } ?: return@mapNotNull null
            if (latest.value.kind == FastagKind.RECHARGE) return@mapNotNull null
            if (sorted.any { it.value.kind == FastagKind.RECHARGE && (it.msg.date to it.msg.uid).let { a -> a.first > latest.msg.date || a.first == latest.msg.date && a.second > latest.msg.uid } }) return@mapNotNull null
            if (latest.value.balance!! >= BigDecimal(LOW_FASTAG_BALANCE)) return@mapNotNull null
            Reminder(
                key = "fastag|$issuer", kind = ReminderKind.FASTAG_LOW, issuer = issuer, status = ReminderStatus.UPCOMING,
                dueDate = null, overdueDays = 0, fastag = latest.value,
                sourceUids = listOf(latest.msg.uid), alerts = emptyList(), lastUpdated = latest.msg.date,
            )
        }
}
