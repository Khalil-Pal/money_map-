package com.jeib.service;

import com.jeib.model.SupportedCurrency;
import com.jeib.model.IncomeAllocation;
import com.jeib.model.TransactionType;
import java.time.LocalDate;

/**
 * What the user entered in the add/edit dialog (or quick-add), before it's checked. Fields may be
 * null or invalid; {@link TransactionService} decides.
 *
 * @param amountText the amount as typed, e.g. "12.50" or "12,5"
 * @param currency   any supported currency; null means the user's main currency
 */
public record TransactionInput(
        TransactionType type,
        String amountText,
        SupportedCurrency currency,
        LocalDate occurredOn,
        String categoryId,
        String note,
        String budgetPlanId,
        IncomeAllocation allocation) {

    public TransactionInput(TransactionType type, String amountText, SupportedCurrency currency,
                            LocalDate occurredOn, String categoryId, String note, String budgetPlanId) {
        this(type, amountText, currency, occurredOn, categoryId, note, budgetPlanId, null);
    }

    public TransactionInput withAllocation(IncomeAllocation value) {
        return new TransactionInput(type, amountText, currency, occurredOn, categoryId, note, budgetPlanId, value);
    }

    public TransactionInput(TransactionType type, String amountText, SupportedCurrency currency,
                            LocalDate occurredOn, String categoryId, String note) {
        this(type, amountText, currency, occurredOn, categoryId, note, null);
    }
}
