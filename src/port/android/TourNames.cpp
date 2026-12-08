// Cup and track names for the Android course picker. Game thread only.
#ifdef __ANDROID__

#include <libultraship.h>
#include "engine/World.h"
#include "engine/Cup.h"
#include "port/Game.h"
#include "TourNames.h"

#include "main.h"
#include "defines.h"

// Mirrors World::NextCup: the battle cup is last and only offered in Battle.
extern "C" int android_tour_cup_count(void) {
    World* world = GetWorld();
    if (world == nullptr || world->Cups.empty()) return 0;
    int count = static_cast<int>(world->Cups.size());
    return gModeSelection == BATTLE ? count : count - 1;
}

// Selects a cup directly, the way World::NextCup/PreviousCup land on one.
extern "C" void android_tour_select_cup(int index) {
    World* world = GetWorld();
    if (world == nullptr || index < 0 || index >= static_cast<int>(world->Cups.size())) return;
    world->SetCupIndex(index);
    world->SetCurrentCup(world->Cups[index]);
    world->Cups[index]->CursorPosition = 0;
}

std::vector<std::string> TourCupNames() {
    std::vector<std::string> names;
    World* world = GetWorld();
    int count = android_tour_cup_count();
    for (int i = 0; i < count; ++i) {
        const char* name = world->Cups[i] ? world->Cups[i]->Name : nullptr;
        names.emplace_back(name ? name : "");
    }
    return names;
}

std::vector<std::string> TourTrackNames() {
    std::vector<std::string> names;
    World* world = GetWorld();
    Cup* cup = world ? world->GetCurrentCup() : nullptr;
    if (cup == nullptr) return names;
    for (const auto& id : cup->mTracks) {
        const TrackInfo* info = gTrackRegistry.GetInfo(id);
        names.emplace_back(info && !info->Name.empty() ? info->Name : id);
    }
    return names;
}

#endif // __ANDROID__
