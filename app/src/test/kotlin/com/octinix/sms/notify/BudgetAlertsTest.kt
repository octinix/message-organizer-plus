package com.octinix.sms.notify

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.finance.SpendCategory
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.Budget
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BudgetAlertsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val nm = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: AppDatabase
    private var spent = BigDecimal("100")
    private var enabled = true
    private lateinit var alerts: BudgetAlerts
    private val dec = YearMonth.of(2026, 12)

    @Before fun setUp() {
        db = AppDatabase.create(context, inMemory = true)
        runBlocking { db.money().upsertBudget(Budget(SpendCategory.FOOD.name, "1000", 1L)) }
        alerts = BudgetAlerts(context, db.money(), { listOf(SpendCategory.FOOD to spent) }, { enabled })
    }

    @After fun tearDown() = db.close()

    private fun count() = shadowOf(nm).allNotifications.size

    @Test fun belowEightyPostsNothing() = runBlocking {
        alerts.check(dec)
        assertEquals(0, count())
    }

    @Test fun eightyPostsOnceNotAgain() = runBlocking {
        spent = BigDecimal("850")
        alerts.check(dec)
        alerts.check(dec)
        assertEquals(1, count())
    }

    @Test fun hundredPostsAfterEighty() = runBlocking {
        spent = BigDecimal("850")
        alerts.check(dec)
        spent = BigDecimal("1050")
        alerts.check(dec)
        alerts.check(dec)
        assertEquals(2, count())
    }

    @Test fun jumpStraightToHundredPostsOneAndNoLateEighty() = runBlocking {
        spent = BigDecimal("1300")
        alerts.check(dec)
        alerts.check(dec)
        assertEquals(1, count())
    }

    @Test fun postsAgainNextMonth() = runBlocking {
        spent = BigDecimal("850")
        alerts.check(dec)
        alerts.check(dec.plusMonths(1))
        assertEquals(2, count())
    }

    @Test fun switchOffPostsNothing() = runBlocking {
        enabled = false
        spent = BigDecimal("1300")
        alerts.check(dec)
        assertEquals(0, count())
    }

    @Test fun categoryWithoutBudgetIsIgnored() = runBlocking {
        db.money().deleteBudget(SpendCategory.FOOD.name)
        spent = BigDecimal("1300")
        alerts.check(dec)
        assertEquals(0, count())
    }

    @Test fun rearmDropsLevelsNoLongerCrossed() = runBlocking {
        spent = BigDecimal("900")
        alerts.check(dec)
        assertEquals(1, count())
        db.money().upsertBudget(Budget(SpendCategory.FOOD.name, "2000", 2L))
        alerts.rearm(dec)
        assertEquals(0, db.money().alertsIn(dec.toString()).size)
        assertEquals(1, count())
        db.money().upsertBudget(Budget(SpendCategory.FOOD.name, "1000", 3L))
        nm.cancelAll()
        alerts.check(dec)
        assertEquals(1, count())
        assertEquals(listOf(80), db.money().alertsIn(dec.toString()).map { it.level })
    }

    @Test fun rearmKeepsLevelsStillCrossed() = runBlocking {
        spent = BigDecimal("900")
        alerts.check(dec)
        db.money().upsertBudget(Budget(SpendCategory.FOOD.name, "1100", 2L))
        alerts.rearm(dec)
        assertEquals(1, db.money().alertsIn(dec.toString()).size)
        alerts.check(dec)
        assertEquals(1, count())
    }

    @Test fun rearmDropsAlertsOfRemovedBudgetAndPostsNothing() = runBlocking {
        spent = BigDecimal("900")
        alerts.check(dec)
        db.money().deleteBudget(SpendCategory.FOOD.name)
        alerts.rearm(dec)
        assertEquals(0, db.money().alertsIn(dec.toString()).size)
        assertEquals(1, count())
    }

    @Test fun rearmLowersHundredToEightyWhenOnlyEightyStillHolds() = runBlocking {
        spent = BigDecimal("1050")
        alerts.check(dec)
        db.money().upsertBudget(Budget(SpendCategory.FOOD.name, "1250", 2L))
        alerts.rearm(dec)
        assertEquals(listOf(80), db.money().alertsIn(dec.toString()).map { it.level })
    }
}
