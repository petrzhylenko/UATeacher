package ua.uateacher.integration.llm;

/** Model tiers (ARCH-09 §8); concrete model ids are pinned in configuration. */
public enum ModelTier {
    PRIMARY,
    RECHECK,
    EXTRACTION,
    LIGHT
}
