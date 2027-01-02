package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import com.jeib.model.ExchangeRates;
import com.jeib.model.IncomeAllocation;
import com.jeib.model.IncomeAllocation.Target;
import com.jeib.model.Money;
import com.jeib.model.SupportedCurrency;
import com.jeib.model.Transaction;
import com.jeib.model.Wallet;
import com.jeib.repository.TransactionRepository;
import com.jeib.service.CurrencyService;
import com.jeib.service.TransactionCommands;
import com.jeib.service.ValidationException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.concurrent.Task;

public final class WalletViewModel {
    final StringProperty available = new SimpleStringProperty("");
    final StringProperty saved = new SimpleStringProperty("");
    private final TransactionRepository rows;
    private final TransactionCommands commands;
    private final CurrencyService currencies;
    private final Clock clock;
    private Task<Wallet.Balance> loading;
    Wallet.Balance balance;

    public WalletViewModel(TransactionRepository rows, TransactionCommands commands,
                           CurrencyService currencies, Clock clock) {
        this.rows = rows;
        this.commands = commands;
        this.currencies = currencies;
        this.clock = clock;
    }

    private static <T> Task<T> work(Callable<T> action) {
        return new Task<>() {
            @Override protected T call() throws Exception { return action.call(); }
        };
    }

    public void reload() {
        if (loading != null) loading.cancel();
        Task<Wallet.Balance> task = work(() -> currencies.balance(rows.wallet(LocalDate.now(clock))));
        loading = task;
        task.setOnSucceeded(event -> {
            if (task != loading) return;
            balance = task.getValue();
            available.set(balance.currency().format(balance.available()));
            saved.set(balance.currency().format(balance.saved()));
        });
        task.setOnFailed(event -> {
            if (task != loading) return;
            balance = null;
            available.set(t("Check the amount and exchange rates."));
            saved.set("");
        });
        Thread.ofVirtual().start(task);
    }

    Task<Void> changeOpening(String text, SupportedCurrency currency) {
        return work(() -> {
            currencies.saveOpening(currency, text);
            return null;
        });
    }

    record Choices(List<Target> targets, ExchangeRates rates) {
        IncomeAllocation preview(Transaction income, Target target, String amount) {
            long portion;
            try {
                portion = Money.parseMinorUnits(amount);
                if (portion == 0 || portion > income.amountMinor()) throw new IllegalArgumentException();
            } catch (IllegalArgumentException | ArithmeticException e) {
                throw new ValidationException(t("Enter an amount up to the income received."));
            }
            try {
                return IncomeAllocation.assign(income.amountMinor(), SupportedCurrency.valueOf(income.currency()),
                        portion, target, rates, income.allocation());
            } catch (IllegalArgumentException | ArithmeticException e) {
                throw new ValidationException(t("Check the amount and exchange rates."));
            }
        }
    }

    boolean received(Transaction entry) {
        return entry != null && entry.type() == com.jeib.model.TransactionType.INCOME
                && !entry.occurredOn().isAfter(LocalDate.now(clock));
    }

    Task<Choices> destinations() {
        return work(() -> new Choices(rows.targets(), currencies.rates()));
    }

    Task<Transaction> allocate(Transaction income, IncomeAllocation allocation) {
        return work(() -> commands.allocate(income, allocation));
    }
}
