package com.tac5studios.codexvoteparty.hooks;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.Shards;
import com.tac5studios.codexvoteparty.reward.PartyItems;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The premium currency as an Elements: Vault currency, so economy mods (Elements: Economy shops and the like) can
 * show and charge it. Everything goes through reflection, so Vault stays optional.
 */
public final class ShardCurrency {

    public static final String ID_PATH = "shards";
    private static final String P = "com.tac5studios.elementsvault.";

    private static Class<?> currencyClass, moneyClass, resultClass, reasonClass, holdingClass;
    private static Object id, currency;

    private ShardCurrency() {}

    /** Called from the mod constructor when Elements: Vault is installed. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void listen() {
        try {
            Class<?> event = Class.forName(P + "event.RegisterCurrencyBackendsEvent");
            Consumer<Object> listener = ShardCurrency::register;
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, (Class) event, (Consumer) listener);
        } catch (Throwable t) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't hook the premium currency into Elements: Vault ({})", t.toString());
        }
    }

    private static void register(Object event) {
        if (!Features.on(Features.Switch.CURRENCY)) return;
        try {
            Class<?> backendClass = Class.forName(P + "backend.CurrencyBackend");
            currencyClass = Class.forName(P + "Currency");
            moneyClass = Class.forName(P + "Money");
            resultClass = Class.forName(P + "Result");
            reasonClass = Class.forName(P + "Result$Reason");
            holdingClass = Class.forName(P + "Holding");
            Class<?> idType = backendClass.getMethod("id").getReturnType();
            id = idType.getMethod("fromNamespaceAndPath", String.class, String.class).invoke(null, CodexVoteParty.MOD_ID, ID_PATH);
            ClassLoader loader = currencyClass.getClassLoader();
            currency = Proxy.newProxyInstance(loader, new Class<?>[]{currencyClass}, ShardCurrency::currencyCall);
            Object backend = Proxy.newProxyInstance(loader, new Class<?>[]{backendClass}, ShardCurrency::backendCall);
            event.getClass().getMethod("register", backendClass).invoke(event, backend);
            CodexVoteParty.LOGGER.info("[VoteParty] Premium currency registered with Elements: Vault as {}.", id);
        } catch (Throwable t) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't register the premium currency with Elements: Vault ({})", t.toString());
        }
    }

    // ---------- Currency ----------

    private static Object currencyCall(Object proxy, Method m, Object[] a) throws Throwable {
        switch (m.getName()) {
            case "id":
                return id;
            case "name":
                return Msg.plain(Configs.settings().currencyColor + Configs.settings().currencyName);
            case "symbol":
                return Configs.settings().currencySymbol;
            case "decimals":
                return 0;
            case "kind":
                return enumValue(m.getReturnType(), "EXTERNAL");
            case "sourceMod":
                return CodexVoteParty.MOD_ID;
            case "capabilities":
                return capabilities();
            case "format":
                if (a != null && a.length == 1 && a[0] instanceof BigInteger b) return Msg.plain(format(b.max(BigInteger.ZERO).longValue()));
                break;
            case "parse":
                return parse((String) a[0]);
            case "icon":
                return PartyItems.strike().copyWithCount(1);
            case "equals":
                return a[0] != null && currencyClass.isInstance(a[0]) && id.equals(currencyClass.getMethod("id").invoke(a[0]));
            case "hashCode":
                return id.hashCode();
            case "toString":
                return String.valueOf(id);
            default:
                break;
        }
        if (m.isDefault()) return InvocationHandler.invokeDefault(proxy, m, a);
        throw new UnsupportedOperationException(m.getName());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object capabilities() throws ClassNotFoundException {
        Class cap = Class.forName(P + "Capability");
        EnumSet set = EnumSet.noneOf(cap);
        for (String c : new String[]{"OFFLINE_READ", "OFFLINE_WRITE", "LIST_ALL"}) set.add(Enum.valueOf(cap, c));
        return set;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumValue(Class<?> type, String name) {
        return Enum.valueOf((Class) type, name);
    }

    /** Readable amount, e.g. "&d1,250 Crystal Shards". */
    public static String format(long amount) {
        var s = Configs.settings();
        return s.currencyColor + String.format(Locale.ROOT, "%,d", amount) + " " + (amount == 1 ? s.currencyNameOne : s.currencyName);
    }

    /** "1250", "1,250", "1.2k", "2m". */
    private static Optional<BigInteger> parse(String text) {
        if (text == null) return Optional.empty();
        String t = text.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("_", "");
        double mult = 1;
        if (t.endsWith("k")) {
            mult = 1_000;
            t = t.substring(0, t.length() - 1);
        } else if (t.endsWith("m")) {
            mult = 1_000_000;
            t = t.substring(0, t.length() - 1);
        }
        try {
            java.math.BigDecimal v = new java.math.BigDecimal(t).multiply(java.math.BigDecimal.valueOf(mult));
            if (v.signum() < 0 || v.stripTrailingZeros().scale() > 0) return Optional.empty();
            return Optional.of(v.toBigIntegerExact());
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    // ---------- CurrencyBackend ----------

    private static Object backendCall(Object proxy, Method m, Object[] a) throws Throwable {
        switch (m.getName()) {
            case "id":
                return id;
            case "currency":
                return currency;
            case "isAvailable":
                return true;
            case "balance":
                return BigInteger.valueOf(Shards.balance((UUID) a[0]));
            case "withdraw":
                return change((UUID) a[0], (BigInteger) a[1], false);
            case "deposit":
                return change((UUID) a[0], (BigInteger) a[1], true);
            case "top":
                return top((Integer) a[0]);
            case "equals":
                return proxy == a[0];
            case "hashCode":
                return System.identityHashCode(proxy);
            case "toString":
                return "VoteParty premium currency backend";
            default:
                break;
        }
        if (m.isDefault()) return InvocationHandler.invokeDefault(proxy, m, a);
        throw new UnsupportedOperationException(m.getName());
    }

    private static Object change(UUID player, BigInteger amount, boolean deposit) throws Exception {
        if (amount == null) return fail("INVALID_AMOUNT", money(BigInteger.ZERO), Component.literal("Invalid amount"));
        Object money = money(amount);
        long n;
        try {
            n = amount.longValueExact();
        } catch (ArithmeticException e) {
            n = -1;
        }
        if (n <= 0) return fail("INVALID_AMOUNT", money, Component.literal("Invalid amount"));
        long before = Shards.balance(player);
        if (deposit) {
            long after = Shards.add(player, n);
            return ok(money, before, after);
        }
        if (!Shards.take(player, n)) {
            return fail("INSUFFICIENT_FUNDS", money, Msg.text("shards_not_enough", "currency", Configs.settings().currencyName));
        }
        return ok(money, before, before - n);
    }

    private static Object money(BigInteger amount) throws Exception {
        return moneyClass.getConstructor(currencyClass, BigInteger.class).newInstance(currency, amount);
    }

    private static Object ok(Object money, long before, long after) throws Exception {
        return resultClass.getMethod("ok", moneyClass, moneyClass, moneyClass)
                .invoke(null, money, money(BigInteger.valueOf(before)), money(BigInteger.valueOf(after)));
    }

    private static Object fail(String reason, Object money, Component message) throws Exception {
        return resultClass.getMethod("fail", reasonClass, moneyClass, Component.class)
                .invoke(null, enumValue(reasonClass, reason), money, message);
    }

    private static List<Object> top(int limit) throws Exception {
        List<Object> out = new ArrayList<>();
        for (Map.Entry<UUID, Long> e : Shards.top(limit)) {
            out.add(holdingClass.getConstructor(UUID.class, moneyClass).newInstance(e.getKey(), money(BigInteger.valueOf(e.getValue()))));
        }
        return out;
    }
}
