package com.depopilot.server.picking;

/** Bir toplayıcının bitmemiş toplama listesi sayısı. */
public record PickerLoad(Long pickerId, Long openLists) {
}
