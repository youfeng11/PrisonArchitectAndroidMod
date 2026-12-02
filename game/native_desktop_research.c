/* Retain the desktop research canvas and the tablet's original close control. */
#include <stdint.h>
#include <stdbool.h>
#include <string.h>

typedef union {
    uint8_t short_size;
    struct { unsigned capacity, size; const char *data; } long_string;
} GameString;
typedef struct { void *widget, *owner; } WidgetReference;
typedef struct { WidgetReference *begin, *end, *capacity; } WidgetVector;
typedef struct { uint8_t reserved[0x28]; GameString name; } DialogComponent;
typedef struct { DialogComponent *component; float x, y; } DialogRenderEvent;
typedef struct { uint8_t *screen; void *button; } ResearchControls;

extern ResearchControls *desktop_research_controls(void);
extern void *desktop_dialog_manager(void);
extern uint8_t *desktop_game_app(void);
extern int desktop_window_id(void *, const GameString *);
extern void desktop_select_mode(void *, int, bool, bool);
extern bool desktop_widget_enabled(const void *);
extern void desktop_dialog_render(void *);
extern void desktop_close_window_id(void *, int);
extern void close_research_tooltip(void);
extern void original_dialog_render_event(void *, DialogRenderEvent *);
extern void desktop_open_research(void *);
extern void desktop_mobile_show(void *);
extern void desktop_mobile_hide_original(void *);
extern void desktop_touch_consumption(void *);
extern void desktop_enable_touch(void *, bool);
extern void desktop_widget_draw(void *, void *);
extern void desktop_widget_visible(void *, bool);
extern void desktop_widget_input(void *, bool);
extern void desktop_widget_children(WidgetVector *, void *);
extern void widget_child(WidgetReference *, void *, const GameString *);
extern void release_widget_reference(void *);
extern void delete_object(void *);

typedef struct { float x, y; } WidgetPoint;
typedef struct { uint8_t reserved[0x14]; int width, height; } WindowManagerSize;
extern const WindowManagerSize *desktop_window_manager(void);
extern void desktop_widget_centre(WidgetPoint *, void *);
extern void desktop_widget_size(WidgetPoint *, void *);

/* ShowPopup has already positioned and measured the desktop dialog. Leave
 * room for its border and for the tablet control drawn above it. Widget
 * geometry uses a bottom-left origin; dialog geometry uses a top-left one. */
void keep_research_tooltip_visible(uint8_t *popup) {
    float *rect = (float *)(popup + 8);
    const WindowManagerSize *display = desktop_window_manager();
    const float margin = 10.0f;
    float right = display->width - rect[2] - margin;
    float bottom = display->height - rect[3] - margin;
    if (rect[0] > right) rect[0] = right;
    if (rect[1] > bottom) rect[1] = bottom;
    if (rect[0] < 0) rect[0] = 0;
    if (rect[1] < 0) rect[1] = 0;

    void *button = desktop_research_controls()->button;
    if (!button) return;
    WidgetPoint centre, size;
    desktop_widget_centre(&centre, button);
    desktop_widget_size(&size, button);
    float button_x = centre.x - size.x * 0.5f;
    float button_y = display->height - centre.y - size.y * 0.5f;
    if (rect[0] + rect[2] <= button_x || rect[0] >= button_x + size.x ||
        rect[1] + rect[3] <= button_y || rect[1] >= button_y + size.y) return;
    float above = button_y - rect[3] - margin;
    float left = button_x - rect[2] - margin;
    if (above >= 0) rect[1] = above;
    else if (left >= 0) rect[0] = left;
}

static GameString borrow(const char *value) {
    return (GameString){.long_string = {1, strlen(value), value}};
}
static const char *string_data(const GameString *value) {
    return value->short_size & 1 ? value->long_string.data : (const char *)value + 1;
}
static int research_window_id(void *manager) {
    GameString name = borrow("Research");
    return manager ? desktop_window_id(manager, &name) : -1;
}
static void restore_map_mode(void) {
    uint8_t *app = desktop_game_app();
    if (app) desktop_select_mode(app + 0x5d8, 0, true, false);
}
static void *child(void *root, const char *name) {
    WidgetReference found = {0};
    GameString key = borrow(name);
    widget_child(&found, root, &key);
    void *widget = found.widget;
    if (found.owner) release_widget_reference(found.owner);
    return widget;
}
static void hide_other_children(void *root, void *keep) {
    WidgetVector children = {0};
    desktop_widget_children(&children, root);
    for (WidgetReference *item = children.begin; item != children.end; ++item) {
        if (item->widget != keep) {
            desktop_widget_visible(item->widget, false);
            desktop_widget_input(item->widget, false);
        }
        if (item->owner) release_widget_reference(item->owner);
    }
    if (children.begin) delete_object(children.begin);
}

void open_desktop_research(uint8_t *screen) {
    if (research_window_id(desktop_dialog_manager()) >= 0) return;
    void *root = *(void **)(screen + 8);
    void *background = child(root, "Background");
    void *button = child(root, "CloseButton");
    /* Keep the existing control in its original parent. Chilli then owns the
     * geometry, localisation, press/release animation, sound and hit testing. */
    if (background && button) {
        hide_other_children(root, background);
        hide_other_children(background, button);
        ResearchControls *controls = desktop_research_controls();
        controls->screen = screen;
        controls->button = button;
        desktop_mobile_show(screen);
    }
    desktop_open_research(0);
}

void close_desktop_research_request(void *manager, int id) {
    ResearchControls *controls = desktop_research_controls();
    uint8_t *screen = controls->screen;
    *controls = (ResearchControls){0};
    close_research_tooltip();
    if (id >= 0) desktop_close_window_id(manager, id);
    restore_map_mode();
    if (screen) desktop_mobile_hide_original(screen);
}

void hide_mobile_research(uint8_t *screen) {
    if (desktop_research_controls()->screen == screen) {
        void *manager = desktop_dialog_manager();
        close_desktop_research_request(manager, research_window_id(manager));
    } else {
        desktop_mobile_hide_original(screen);
    }
}

/* A visible tablet panel normally consumes and deletes legacy input before
 * DialogManager::Update sees it. This panel deliberately hosts a legacy canvas,
 * so keep its input until that update. Other tablet panels retain their rules. */
void consume_desktop_research_touch(void *app) {
    if (research_window_id(desktop_dialog_manager()) < 0) desktop_touch_consumption(app);
}
bool desktop_research_update_enabled(const void *widget) {
    if (research_window_id(desktop_dialog_manager()) >= 0) return true;
    return desktop_widget_enabled(widget);
}
void enable_desktop_research_touch(void *controller, bool enabled) {
    if (research_window_id(desktop_dialog_manager()) >= 0) enabled = true;
    desktop_enable_touch(controller, enabled);
}
void render_desktop_research_dialogs(void *manager) {
    desktop_dialog_render(manager);
    ResearchControls *controls = desktop_research_controls();
    if (!controls->screen) return;
    if (research_window_id(manager) < 0) {
        close_desktop_research_request(manager, -1);
        return;
    }
    uint8_t *ui = *(uint8_t **)(desktop_game_app() + 0x768);
    desktop_widget_draw(controls->button, *(void **)(ui + 0x38));
}
void render_mobile_research_component(void *window, DialogRenderEvent *event) {
    if (desktop_research_controls()->button && event && event->component &&
            !strcmp(string_data(&event->component->name), "CloseScreen")) {
        /* Remove the desktop X's invisible hit region as well as its artwork. */
        float *bounds = (float *)((uint8_t *)event->component + 0x10);
        bounds[0] = bounds[1] = -10000;
        bounds[2] = bounds[3] = 0;
        return;
    }
    original_dialog_render_event(window, event);
}

typedef struct {
    uint8_t reserved[0x34];
    int x, y, narrow_x, narrow_y;
} DesktopResearchItem;

typedef struct {
    uint8_t reserved[0x18];
    float width, height;
} DesktopCanvas;

extern int research_item_count(void);
extern const DesktopResearchItem *research_item(int);
extern void original_canvas_size(void *, float, float);

/* RenderCanvas computes its scale from the viewport and selects wide/narrow
 * coordinates itself. Extend the scrollable area at the same scale instead of
 * shrinking newly added nodes or moving the definitions to arbitrary gaps. */
void resize_desktop_research_canvas(DesktopCanvas *canvas, float width, float height,
                                    const uint8_t *window) {
    float scale = *(const float *)(window + 0x7c);
    if (scale > 0 && scale < 100 && canvas->height > 0) {
        int narrow = canvas->width / canvas->height < 1.5f;
        unsigned count = research_item_count();
        for (unsigned id = 1; id < count; ++id) {
            const DesktopResearchItem *item = research_item(id);
            if (!item) continue;
            int x = item->x, y = item->y;
            if (narrow) {
                if (item->narrow_x != INT32_MIN) x = item->narrow_x;
                if (item->narrow_y != INT32_MIN) y = item->narrow_y;
            }
            float right = ((float)x + 120) * scale;
            float bottom = ((float)y + 140) * scale;
            if (right > width) width = right;
            if (bottom > height) height = bottom;
        }
    }
    original_canvas_size(canvas, width, height);
}

/* v49 libc++ basic_string<uint32_t>: a short string stores its first code
 * point at +4. Both native popup insertion methods copy the supplied range. */
typedef union {
    struct { unsigned flags, length; const uint32_t *data; } large;
    struct { unsigned flags; uint32_t data[2]; } small;
} PopupText;
typedef struct { const uint32_t *data; unsigned length; } TextPart;
typedef struct { uint32_t colour; float font_size; } PopupStyle;

extern void original_popup_lines(void *, const PopupText *, int, int);
extern void original_popup_line(void *, const PopupText *, int);
extern void original_popup_blank(void *);
extern const PopupStyle *original_popup_style(int);
extern float original_text_part_width(void *, const TextPart *, float);

static unsigned paragraph_break(const uint32_t *at, unsigned remaining) {
    if (*at == '\n') return 1;
    if (*at == '\r') return 1 + (remaining > 1 && at[1] == '\n');
    if (*at != '\\') return 0;
    /* Some stock tablet translations spell the escape as backslash-space-n. */
    unsigned i = 1;
    while (i < remaining && at[i] == ' ') ++i;
    return i < remaining && at[i] == 'n' ? i + 1 : 0;
}

static bool east_asian(uint32_t c) {
    return (c >= 0x2e80 && c <= 0x9fff) || (c >= 0xac00 && c <= 0xd7af) ||
           (c >= 0xf900 && c <= 0xfaff) || (c >= 0xff00 && c <= 0xffef) ||
           (c >= 0x20000 && c <= 0x323af);
}

static bool fits_line(const uint32_t *start, unsigned count, float size, int width) {
    TextPart part = {start, count};
    /* DefaultMultiLineTextClient::TextWidth reads the active game renderer. */
    return original_text_part_width(0, &part, size) <= width;
}

static unsigned fitted_prefix(const uint32_t *start, unsigned count, float size, int width) {
    unsigned lo = 1, hi = 1;
    while (hi < count && fits_line(start, hi, size, width)) {
        lo = hi;
        hi = hi > count / 2 ? count : hi * 2;
    }
    if (hi == 1 || fits_line(start, hi, size, width)) return hi;
    while (hi - lo > 1) {
        unsigned middle = lo + (hi - lo) / 2;
        if (fits_line(start, middle, size, width)) lo = middle;
        else hi = middle;
    }
    /* Preserve Latin words embedded in Chinese where a prior break exists. */
    unsigned cut = lo;
    while (cut && start[cut] != ' ' && start[cut - 1] != ' ' &&
           !east_asian(start[cut]) && !east_asian(start[cut - 1])) --cut;
    return cut ? cut : lo;
}

void add_research_tooltip_lines(void *popup, const PopupText *text, int style, int width) {
    bool large = text->small.flags & 1;
    const uint32_t *at = large ? text->large.data : text->small.data;
    unsigned remaining = large ? text->large.length : (uint8_t)text->small.flags >> 1;
    if (remaining == 0 || width <= 0) {
        original_popup_lines(popup, text, style, width);
        return;
    }
    while (remaining) {
        unsigned n = 0, separator = 0;
        bool wrap_glyphs = false;
        while (n < remaining && !(separator = paragraph_break(at + n, remaining - n))) {
            if (east_asian(at[n])) wrap_glyphs = true;
            ++n;
        }
        if (!n) {
            original_popup_blank(popup);
        } else if (!wrap_glyphs) {
            PopupText paragraph = {.large = {1, n, at}};
            original_popup_lines(popup, &paragraph, style, width);
        } else {
            float size = original_popup_style(style)->font_size;
            for (unsigned offset = 0; offset < n;) {
                unsigned length = fitted_prefix(at + offset, n - offset, size, width);
                PopupText line = {.large = {1, length, at + offset}};
                original_popup_line(popup, &line, style);
                offset += length;
                while (offset < n && at[offset] == ' ') ++offset;
            }
        }
        at += n + separator;
        remaining -= n + separator;
        if (separator) while (remaining && *at == ' ') { ++at; --remaining; }
    }
}
