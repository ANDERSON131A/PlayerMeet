package org.bukkit.command; public interface CommandSender { void sendMessage(String text); boolean hasPermission(String permission); }
