package me.fire.firediscord;

import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * Wraps the console sender and records everything the command sends to it,
 * so that output can be shown back in Discord.
 * <p>
 * It behaves exactly like the real console sender for every other call
 * (permissions, isOp, etc.), it only records the messages.
 */
public final class CapturedSender {

    private CapturedSender() {
    }

    public static CommandSender wrap(CommandSender real, List<String> output) {
        InvocationHandler handler = (proxy, method, args) -> {
            String name = method.getName();

            // Record everything the command sends to the sender
            if (name.startsWith("send")) {
                collect(output, args);
                return null; // all send* methods on CommandSender are void
            }
            if (name.equals("equals")) {
                return proxy == args[0];
            }
            if (name.equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (name.equals("toString")) {
                return "CapturedSender(" + real + ")";
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        };
        return (CommandSender) Proxy.newProxyInstance(
                CapturedSender.class.getClassLoader(),
                new Class<?>[]{CommandSender.class, ConsoleCommandSender.class},
                handler);
    }

    private static void collect(List<String> output, Object[] args) {
        if (args == null) {
            return;
        }
        for (Object arg : args) {
            if (arg instanceof String s) {
                output.add(s);
            } else if (arg instanceof String[] arr) {
                for (String s : arr) {
                    output.add(s);
                }
            } else if (arg instanceof Object[] arr) {
                for (Object o : arr) {
                    String text = toText(o);
                    if (text != null) {
                        output.add(text);
                    }
                }
            } else if (arg instanceof Iterable<?> iterable) {
                for (Object o : iterable) {
                    String text = toText(o);
                    if (text != null) {
                        output.add(text);
                    }
                }
            } else {
                String text = toText(arg);
                if (text != null) {
                    output.add(text);
                }
            }
        }
    }

    /**
     * Converts an Adventure Component (Paper) to plain text.
     * Returns null if the object is not a component. Done reflectively so the
     * plugin also works on servers without the Adventure API.
     */
    private static String toText(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof String s) {
            return s;
        }
        try {
            Class<?> componentClass = Class.forName("net.kyori.adventure.text.Component");
            Object component = o;
            if (!componentClass.isInstance(o)) {
                try {
                    component = o.getClass().getMethod("asComponent").invoke(o);
                } catch (NoSuchMethodException e) {
                    return null;
                }
            }
            Class<?> serializerClass = Class.forName("net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer");
            Object serializer = serializerClass.getMethod("plainText").invoke(null);
            return (String) serializerClass.getMethod("serialize", componentClass).invoke(serializer, component);
        } catch (Throwable t) {
            return null;
        }
    }
}
