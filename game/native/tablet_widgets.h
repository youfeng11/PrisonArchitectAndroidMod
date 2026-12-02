#pragma once

#include "engine.h"

typedef struct { void *widget, *owner; } WidgetReference;
extern void widget_child(WidgetReference *, void *, const GameString *);
extern void release_widget_reference(void *);
