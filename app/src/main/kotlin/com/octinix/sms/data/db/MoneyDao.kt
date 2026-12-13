package com.octinix.sms.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MoneyDao {
    @Query("SELECT * FROM category_override")
    fun overridesFlow(): Flow<List<CategoryOverride>>

    @Query("SELECT * FROM category_override")
    suspend fun overridesOnce(): List<CategoryOverride>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(o: CategoryOverride)

    @Query("SELECT * FROM budget")
    fun budgetsFlow(): Flow<List<Budget>>

    @Query("SELECT * FROM budget")
    suspend fun budgetsOnce(): List<Budget>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(b: Budget)

    @Query("DELETE FROM budget WHERE category = :category")
    suspend fun deleteBudget(category: String)

    @Query("SELECT COUNT(*) > 0 FROM budget_alert WHERE category = :category AND month = :month AND level = :level")
    suspend fun alertSent(category: String, month: String, level: Int): Boolean

    @Query("SELECT * FROM budget_alert WHERE month = :month")
    suspend fun alertsIn(month: String): List<BudgetAlert>

    @Query("SELECT * FROM budget_alert")
    suspend fun alertsOnce(): List<BudgetAlert>

    @Query("DELETE FROM budget_alert WHERE category = :category AND month = :month AND level = :level")
    suspend fun deleteAlert(category: String, month: String, level: Int)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markAlert(a: BudgetAlert)
}
