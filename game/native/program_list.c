/* Mod compatibility fixes for the tablet's program list. */
#include "tablet_widgets.h"
#include <string.h>

extern void original_program_entry(WidgetReference *, void *, const void *);
extern void widget_consume_input(void *, bool);

static void allow_parent_gestures(void *root, const char *name) {
    GameString key = borrow_string(name, strlen(name));
    WidgetReference child = {0};
    widget_child(&child, root, &key);
    if (child.widget) widget_consume_input(child.widget, false);
    if (child.owner) release_widget_reference(child.owner);
}

void create_scrollable_program_entry(WidgetReference *result, void *screen, const void *title) {
    original_program_entry(result, screen, title);
    /* Keep native enabled states and click delegates. Only let gestures bubble
     * to the enclosing ScrollView, including drags beginning on disabled rows. */
    widget_consume_input(result->widget, false);
    allow_parent_gestures(result->widget, "ReportsTabContentButton");
    allow_parent_gestures(result->widget, "NewProgramsDisabledInputs");
}
