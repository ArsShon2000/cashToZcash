package com.cashtozcash.terminal.transaction.service;

import com.cashtozcash.terminal.rate.Quote;
import com.cashtozcash.terminal.rate.RateService;
import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.cashtozcash.terminal.wallet.ZcashWallet;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Сколько наличных терминал может принять: столько, на сколько хватит ZEC в кошельке, но не больше лимита операции.
 * Киоск не берёт купюры, если выплатить за них нечем, — иначе деньги клиента останутся в кассете без ZEC.
 *
 * <pre>
 * доступно  = баланс − резерв на комиссию сети
 * макс. ₸   = доступно × курс × (1 − запас на курс) / (1 − комиссия терминала), вниз до 1 000 ₸
 * лимит     = min(terminal.rate.max-amount-kzt, макс. ₸)
 * </pre>
 *
 * Баланс кэшируется на {@code terminal.payout.balance-cache} (10 с), после выплаты сбрасывается.
 */
@Service
public class PayoutCapacity {

    private static final Logger log = LoggerFactory.getLogger(PayoutCapacity.class);
    /** Самая мелкая купюра: лимит округляется вниз до неё. */
    static final int MIN_NOTE_KZT = 1000;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal ZATOSHI_PER_ZEC = BigDecimal.valueOf(100_000_000L);

    /**
     * @param accepting        можно начинать операцию
     * @param maxAmountKzt     лимит операции сейчас, ₸
     * @param spendableZatoshi баланс кошелька; null — кошелёк не ответил
     * @param reason           почему не принимаем (для киоска и админки); null — принимаем
     */
    public record Status(boolean accepting, int maxAmountKzt, Long spendableZatoshi, String reason) {}

    private final ZcashWallet wallet;
    private final RateService rates;
    private final long reserveZatoshi;
    private final BigDecimal rateMarginPercent;
    private final Duration cacheFor;

    private volatile Status cached;
    private volatile Instant cachedAt = Instant.EPOCH;

    public PayoutCapacity(ZcashWallet wallet, RateService rates,
            @Value("${terminal.payout.reserve-zatoshi:50000}") long reserveZatoshi,
            @Value("${terminal.payout.rate-margin-percent:2}") BigDecimal rateMarginPercent,
            @Value("${terminal.payout.balance-cache:10s}") Duration cacheFor) {
        this.wallet = wallet;
        this.rates = rates;
        this.reserveZatoshi = reserveZatoshi;
        this.rateMarginPercent = rateMarginPercent;
        this.cacheFor = cacheFor;
    }

    /** Можно ли сейчас принимать наличные и сколько. */
    public Status status() {
        Status s = cached;
        if (s != null && Instant.now().isBefore(cachedAt.plus(cacheFor))) {
            return s;
        }
        s = compute();
        cached = s;
        cachedAt = Instant.now();
        return s;
    }

    /** Хватит ли кошелька на выплату {@code quote} прямо сейчас (баланс без кэша). */
    public boolean canPay(Quote quote) {
        try {
            return wallet.spendableBalanceZatoshi() >= quote.amountZatoshi() + reserveZatoshi;
        } catch (RuntimeException e) {
            log.warn("balance check failed: {}", e.getMessage());
            return false;
        } finally {
            invalidate();
        }
    }

    /** Баланс изменился (была выплата) — пересчитать при следующем запросе. */
    public void invalidate() {
        cached = null;
    }

    private Status compute() {
        int configMax = rates.maxAmountKzt();
        long spendable;
        try {
            spendable = wallet.spendableBalanceZatoshi();
        } catch (WalletNotReadyException e) {
            return new Status(false, 0, null, "кошелёк терминала ещё синхронизируется");
        } catch (RuntimeException e) {
            log.warn("wallet balance unavailable: {}", e.getMessage());
            return new Status(false, 0, null, "кошелёк терминала недоступен");
        }
        int max = Math.min(configMax, maxKztFor(spendable));
        if (max < MIN_NOTE_KZT) {
            return new Status(false, 0, spendable, "в кошельке терминала закончились ZEC");
        }
        return new Status(true, max, spendable, null);
    }

    /** Самая большая сумма в ₸ (кратная 1 000), за которую кошелёк сможет заплатить. */
    int maxKztFor(long spendableZatoshi) {
        long available = spendableZatoshi - reserveZatoshi;
        if (available <= 0) {
            return 0;
        }
        BigDecimal one = BigDecimal.ONE;
        BigDecimal netKzt = BigDecimal.valueOf(available)
                .multiply(rates.current().kztPerZec())
                .divide(ZATOSHI_PER_ZEC, 8, RoundingMode.DOWN)
                .multiply(one.subtract(rateMarginPercent.divide(HUNDRED, 8, RoundingMode.UP)));
        BigDecimal grossKzt = netKzt.divide(one.subtract(rates.feePercent().divide(HUNDRED, 8, RoundingMode.UP)),
                0, RoundingMode.DOWN);
        long kzt = grossKzt.longValue() / MIN_NOTE_KZT * MIN_NOTE_KZT;
        return (int) Math.min(kzt, Integer.MAX_VALUE);
    }
}
