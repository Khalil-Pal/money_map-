package com.jeib.model;

import static com.jeib.model.SupportedCurrency.*;
import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WalletTest {
    private final ExchangeRates rates = new ExchangeRates(USD, Map.of(
            ILS,new BigDecimal("0.5"),EUR,new BigDecimal("1.25")));

    @Test void netByCurrencyIsRoundedOnce() {
        var wallet = new Wallet();
        wallet.add(ILS,1);
        wallet.add(ILS,1);
        wallet.add(EUR,100);
        wallet.saved(EUR,20);
        var result = wallet.calculate(rates,100,USD);
        assertEquals(201,result.available());
        assertEquals(25,result.saved());
        wallet.add(TRY,1);
        assertThrows(IllegalStateException.class, () -> wallet.calculate(rates,0,USD));
    }

    @Test void allocationIsPartialAndTheCreditedValueIsStable() {
        var target = new IncomeAllocation.Target("p","Trip",false,EUR,10000);
        var assigned = IncomeAllocation.assign(1000,ILS,500,target,rates,null);
        assertEquals(200,assigned.credit());
        assertEquals(500,assigned.amount());
        assertSame(assigned,IncomeAllocation.assign(1000,ILS,500,target,new ExchangeRates(USD,Map.of()),assigned));
        assertThrows(IllegalArgumentException.class,() -> IncomeAllocation.assign(1000,ILS,1001,target,rates,null));
        assertThrows(IllegalArgumentException.class,() -> IncomeAllocation.assign(1000,ILS,0,target,rates,null));
        assertThrows(IllegalArgumentException.class,() -> IncomeAllocation.assign(1000,ILS,1,target,rates,null));
        assertThrows(IllegalArgumentException.class,() -> IncomeAllocation.assign(1000,TRY,500,target,rates,null));
    }
}
