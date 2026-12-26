# The shrinker is only there for the libraries. Purr Pet's own code stays whole, since widgets start taps and
# background work by class name.
-dontobfuscate
-keep class com.thangkieu.purrpet.** { *; }
-keep class androidx.glance.** { *; }
