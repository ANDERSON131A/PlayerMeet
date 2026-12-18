package org.bukkit.plugin; public class RegisteredServiceProvider<T> { private final T value; public RegisteredServiceProvider(T value){this.value=value;} public T getProvider(){return value;} }
