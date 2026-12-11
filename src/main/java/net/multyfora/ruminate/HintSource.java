package net.multyfora.ruminate;

@FunctionalInterface
public interface HintSource {

    void collect(Hints hints);
}
