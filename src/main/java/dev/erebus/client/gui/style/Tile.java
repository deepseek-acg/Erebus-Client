package dev.erebus.client.gui.style;

import dev.erebus.client.module.Module;
import dev.erebus.client.render.font.Icon;

import java.util.function.BooleanSupplier;

/**
 * Something a menu lists: a module, or one of the other things in the menu, such as a page or the map.
 *
 * @param id     what it is known by: the module's name, or the page's id
 * @param on     whether it is switched on; always false for something that isn't a switch
 * @param press  a left click
 * @param module the module, or null
 */
record Tile(String id, String label, String tip, Icon icon, BooleanSupplier on, Runnable press, Module module) {
}
