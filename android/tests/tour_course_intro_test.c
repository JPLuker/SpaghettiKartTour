// Extracted native race intro menu setup. Android keeps the pre-race camera,
// but supplies its own title overlay; desktop retains the original menu items.
#include <stdio.h>
#include <string.h>
#include <stdbool.h>

typedef signed char s8;
typedef short s16;
typedef int s32;
typedef unsigned char u8;
typedef unsigned short u16;
typedef unsigned int u32;
typedef float f32;
typedef double f64;
typedef struct { u32 w0, w1; } Gfx;

#define GRAND_PRIX 0
#define TIME_TRIALS 1
#define VERSUS 2
#define MENU_ITEM_PRIORITY_0 0
#define MENU_ITEM_PRIORITY_1 1
#define MENU_ITEM_PRIORITY_2 2
enum { MENU_ITEM_NONE, MENU_ITEM_TYPE_096 = 0x96, MENU_ITEM_TYPE_097, MENU_ITEM_TYPE_098, MENU_ITEM_PAUSE = 0x200,
       MENU_ITEM_TYPE_0BE, MENU_ITEM_TYPE_10E, MENU_ITEM_END_COURSE_OPTION, MENU_ITEM_UI_NO_CONTROLLER };

typedef struct {
    s32 type, state, column, row, param1, param2, D_8018DEE0_index;
    f32 paramf;
    s8 visible, priority;
} MenuItem;

static MenuItem sItems[16];
static int sItemCount;
static void add_menu_item(s32 type, s32 column, s32 row, s8 priority) {
    // The parts of the stock add_menu_item these three types use.
    MenuItem* m = &sItems[sItemCount++];
    memset(m, 0, sizeof *m);
    m->type = type;
    m->column = column;
    m->row = row;
    m->priority = priority;
    m->visible = 1;
    m->param1 = 0;
}

static u8* sTKMK00_LowResBuffer;
static s32* sGPPointsCopy;
static s32 sMemory[0x500];
static void* get_next_available_memory_addr(u32 size) { (void) size; return sMemory; }
static s32 gTransitionType[5];
static s32 D_8018E838[4];
static void clear_menu_textures(void) {}
static void func_8009A344(void) {}
static void clear_menus(void) { sItemCount = 0; }
static void func_80092258(void) {}
static void func_800B5F30(void) {}
static int sEditor, sSceneTour;
static bool Editor_IsEnabled(void) { return sEditor; }
static bool CM_IsTourEnabled(void) { return sSceneTour; }
static s32 gModeSelection, D_8015F890, gDemoUseController, gPlayerCountSelection1 = 1;
static u32 gControllerBits = 1;
static s32 D_80164A28;
static s32 D_800DC540;
static const char* gCupNames[] = { "mushroom cup" };
struct Props { const char* Name; };
static struct Props sProps = { "luigi raceway" };
static struct Props* CM_GetProps(void) { return &sProps; }
static s32 get_string_width(const char* s) { return (s32) strlen(s) * 8; }

static Gfx sList[64];
static Gfx* gDisplayListHead = sList;
static int sBars; // letterbox bars drawn this frame
static int sTopBar, sBottomBar; // the last bars drawn, in canvas rows
static Gfx* func_80098FC8_wide(Gfx* g, s32 a, s32 b, s32 c, s32 d) {
    (void) a; (void) c;
    if (b == 0) sTopBar = d;
    else sBottomBar = 0xEF - b;
    sBars++;
    return g;
}

// Portrait bar reach (TourMenu.c's tour_intro_bar, copied in too).
static int gTourHudMode = 1;
static float gTourHudSafeTop = 0.0f, gTourHudSafeBottom = 0.0f;
static float sAspect = 16.0f / 9.0f;
static float OTRGetAspectRatio(void) { return sAspect; }
s32 tour_intro_bar(s32 height, int bottom);
#define TOUR_BAR_TOP(h) tour_intro_bar((h), 0)
#define TOUR_BAR_BOTTOM(h) tour_intro_bar((h), 1)

void func_800A9208(MenuItem* arg0, s32 columnTarget);
void func_800ABCF4(MenuItem* arg0);
void func_800ABF68(MenuItem* arg0);

#include "course_intro_engine.inc"

static MenuItem* item(s32 type) {
    for (int i = 0; i < sItemCount; i++)
        if (sItems[i].type == type) return &sItems[i];
    return NULL;
}

/* One frame of the three items, as the menu update and draw loops run them. */
static void frame(int* cupShown, int* courseShown) {
    sBars = 0;
    MenuItem* cup = item(MENU_ITEM_TYPE_096);
    MenuItem* course = item(MENU_ITEM_TYPE_097);
    MenuItem* bars = item(MENU_ITEM_TYPE_098);
    if (cup) func_800ABC38(cup);
    if (course) func_800ABEAC(course);
    if (bars) func_800A2D1C(bars);
    // On screen: still alive, and the text's row inside the 240-line frame.
    *cupShown = item(MENU_ITEM_TYPE_096) && cup->row > -0x10;
    *courseShown = item(MENU_ITEM_TYPE_097) && course->row < 0xF0;
}

static void setup(s32 mode) {
    memset(sItems, 0, sizeof sItems);
    sItemCount = 0;
    gModeSelection = mode;
    func_80091FA4();
}

static int failures;
#define CHECK(c, ...)                   \
    do {                                \
        if (!(c)) {                     \
            printf(__VA_ARGS__);        \
            printf("\n");               \
            failures++;                 \
        }                               \
    } while (0)

/* Frames each part stays on screen, from the race's setup until all are gone. */
static void run(int stagingFrames, int* cupFrames, int* courseFrames, int* barFrames, int* total) {
    *cupFrames = *courseFrames = *barFrames = 0;
    int f;
    for (f = 0; f < 600; f++) {
        if (stagingFrames > 0) D_80164A28 = f < stagingFrames ? 1 : 2;
        else D_80164A28 = 0;
        int cup, course;
        frame(&cup, &course);
        *cupFrames += cup;
        *courseFrames += course;
        *barFrames += sBars > 0;
        // The stock items end themselves by setting their type to 0.
        if (!item(MENU_ITEM_TYPE_096) && !item(MENU_ITEM_TYPE_097) && !item(MENU_ITEM_TYPE_098)) break;
    }
    *total = f;
}

int main(void) {
    int cup, course, bars, total;

    setup(GRAND_PRIX);
#ifdef __ANDROID__
    CHECK(!item(MENU_ITEM_TYPE_096) && !item(MENU_ITEM_TYPE_097) && !item(MENU_ITEM_TYPE_098),
          "Tour must not draw stock intro titles or bands");
    for (int staging = 0; staging <= 180; staging += 90) {
        setup(GRAND_PRIX);
        run(staging, &cup, &course, &bars, &total);
        CHECK(bars == 0 && cup == 0 && course == 0, "stock intro UI leaked on Android");
    }
#else
    CHECK(item(MENU_ITEM_TYPE_096) && item(MENU_ITEM_TYPE_097) && item(MENU_ITEM_TYPE_098),
          "original desktop titles and letterbox must remain");
    run(0, &cup, &course, &bars, &total);
    CHECK(cup >= 15 && course >= 5 && total < 120, "desktop intro stopped running");
    setup(GRAND_PRIX);
    run(120, &cup, &course, &bars, &total);
    CHECK(bars >= 120 && cup >= 120 && course >= 120 && total < 180, "desktop drive-in intro changed");
#endif
    sEditor = 1;
    setup(GRAND_PRIX);
    CHECK(!item(MENU_ITEM_TYPE_096), "no intro in the editor");
    sEditor = 0;
    sSceneTour = 1;
    setup(GRAND_PRIX);
    CHECK(!item(MENU_ITEM_TYPE_096), "no intro under the port's scene tour camera");

    if (failures) {
        printf("tour_course_intro_test: %d failure(s)\n", failures);
        return 1;
    }
    printf("tour_course_intro_test: all passed\n");
    return 0;
}
