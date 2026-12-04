#pragma once

#include <string>
#include <vector>

extern "C" int android_tour_cup_count(void);
std::vector<std::string> TourCupNames();
std::vector<std::string> TourTrackNames();
