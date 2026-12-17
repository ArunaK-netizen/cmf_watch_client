package com.cmfwatch.companion.domain.models

/**
 * High-level sports categories for grouping CMF Watch sports modes in the picker.
 */
enum class SportCategory(val displayName: String) {
    RUNNING_WALKING("Running & Walking"),
    CYCLING("Cycling & Wheeling"),
    OUTDOOR_WINTER("Outdoor & Winter"),
    FITNESS_GYM("Fitness & Gym"),
    BALL_SPORTS("Ball Sports"),
    COMBAT("Combat & Martial Arts"),
    DANCE("Dance"),
    WATER_ICE("Water & Ice"),
    LEISURE("Leisure & Games")
}

/**
 * CMF Watch sport modes keyed by the one-byte sport code the watch writes into
 * WORKOUT_SUMMARY records (byte offset 6).
 *
 * Codes follow Gadgetbridge's independent CMF Watch Pro implementation (CmfActivityType),
 * which was derived from real watch traffic. An unknown code decodes to [UNKNOWN] rather
 * than being silently relabelled as some other sport.
 */
enum class CmfSport(
    val id: Int,
    val displayName: String,
    val category: SportCategory,
    val isGpsEnabled: Boolean = false
) {
    INDOOR_RUN(0x03, "Indoor Run", SportCategory.RUNNING_WALKING),
    OUTDOOR_RUN(0x02, "Outdoor Run", SportCategory.RUNNING_WALKING, isGpsEnabled = true),
    OUTDOOR_WALK(0x01, "Outdoor Walk", SportCategory.RUNNING_WALKING, isGpsEnabled = true),
    INDOOR_WALK(0x19, "Indoor Walk", SportCategory.RUNNING_WALKING),
    OUTDOOR_CYCLE(0x05, "Outdoor Cycling", SportCategory.CYCLING, isGpsEnabled = true),
    INDOOR_CYCLE(0x72, "Indoor Cycling", SportCategory.CYCLING),
    MOUNTAIN_HIKE(0x04, "Mountain Hike", SportCategory.OUTDOOR_WINTER, isGpsEnabled = true),
    HIKING(0x1A, "Hiking", SportCategory.OUTDOOR_WINTER, isGpsEnabled = true),
    CROSS_TRAINER(0x18, "Cross Trainer", SportCategory.FITNESS_GYM),
    FREE_TRAINING(0x10, "Free Training", SportCategory.FITNESS_GYM),
    STRENGTH_TRAINING(0x13, "Strength Training", SportCategory.FITNESS_GYM),
    YOGA(0x0F, "Yoga", SportCategory.FITNESS_GYM),
    BOXING(0x21, "Boxing", SportCategory.COMBAT),
    ROWER(0x0E, "Rowing Machine", SportCategory.FITNESS_GYM),
    DYNAMIC_CYCLE(0x0D, "Dynamic Cycle", SportCategory.CYCLING),
    STAIR_STEPPER(0x73, "Stair Stepper", SportCategory.FITNESS_GYM),
    TREADMILL(0x26, "Treadmill", SportCategory.RUNNING_WALKING),
    KICKBOXING(0x35, "Kickboxing", SportCategory.COMBAT),
    HIIT(0x5C, "HIIT", SportCategory.FITNESS_GYM),
    FITNESS_EXERCISES(0x4E, "Fitness Exercises", SportCategory.FITNESS_GYM),
    JUMP_ROPE(0x06, "Jump Rope", SportCategory.FITNESS_GYM),
    PILATES(0x2C, "Pilates", SportCategory.FITNESS_GYM),
    CROSSFIT(0x74, "Crossfit", SportCategory.FITNESS_GYM),
    FUNCTIONAL_TRAINING(0x2E, "Functional Training", SportCategory.FITNESS_GYM),
    PHYSICAL_TRAINING(0x2F, "Physical Training", SportCategory.FITNESS_GYM),
    TAEKWONDO(0x25, "Taekwondo", SportCategory.COMBAT),
    TAE_BO(0x50, "Tae Bo", SportCategory.COMBAT),
    CROSS_COUNTRY_RUNNING(0x1B, "Cross Country Running", SportCategory.RUNNING_WALKING, isGpsEnabled = true),
    KARATE(0x29, "Karate", SportCategory.COMBAT),
    FENCING(0x54, "Fencing", SportCategory.COMBAT),
    CORE_TRAINING(0x4B, "Core Training", SportCategory.FITNESS_GYM),
    KENDO(0x75, "Kendo", SportCategory.COMBAT),
    HORIZONTAL_BAR(0x56, "Horizontal Bar", SportCategory.FITNESS_GYM),
    PARALLEL_BAR(0x57, "Parallel Bar", SportCategory.FITNESS_GYM),
    COOLDOWN(0x92, "Cooldown", SportCategory.FITNESS_GYM),
    CROSS_TRAINING(0x2B, "Cross Training", SportCategory.FITNESS_GYM),
    SIT_UPS(0x11, "Sit-ups", SportCategory.FITNESS_GYM),
    FITNESS_GAMING(0x4D, "Fitness Gaming", SportCategory.FITNESS_GYM),
    AEROBIC_EXERCISE(0x94, "Aerobic Exercise", SportCategory.FITNESS_GYM),
    ROLLING(0x95, "Rolling", SportCategory.FITNESS_GYM),
    FLEXIBILITY(0x31, "Flexibility", SportCategory.FITNESS_GYM),
    GYMNASTICS(0x23, "Gymnastics", SportCategory.FITNESS_GYM),
    TRACK_AND_FIELD(0x27, "Track & Field", SportCategory.RUNNING_WALKING),
    PUSH_UPS(0x67, "Push-ups", SportCategory.FITNESS_GYM),
    BATTLE_ROPE(0x99, "Battle Rope", SportCategory.FITNESS_GYM),
    SMITH_MACHINE(0x9A, "Smith Machine", SportCategory.FITNESS_GYM),
    PULL_UPS(0x66, "Pull-ups", SportCategory.FITNESS_GYM),
    PLANK(0x68, "Plank", SportCategory.FITNESS_GYM),
    JAVELIN(0x9E, "Javelin", SportCategory.FITNESS_GYM),
    LONG_JUMP(0x6C, "Long Jump", SportCategory.FITNESS_GYM),
    HIGH_JUMP(0x6A, "High Jump", SportCategory.FITNESS_GYM),
    TRAMPOLINE(0x5F, "Trampoline", SportCategory.FITNESS_GYM),
    DUMBBELL(0x9F, "Dumbbell", SportCategory.FITNESS_GYM),
    BELLY_DANCE(0x76, "Belly Dance", SportCategory.DANCE),
    JAZZ_DANCE(0x77, "Jazz Dance", SportCategory.DANCE),
    LATIN_DANCE(0x33, "Latin Dance", SportCategory.DANCE),
    BALLET(0x36, "Ballet", SportCategory.DANCE),
    STREET_DANCE(0x34, "Street Dance", SportCategory.DANCE),
    ZUMBA(0x9B, "Zumba", SportCategory.DANCE),
    OTHER_DANCE(0x78, "Other Dance", SportCategory.DANCE),
    ROLLER_SKATING(0x58, "Roller Skating", SportCategory.CYCLING, isGpsEnabled = true),
    MARTIAL_ARTS(0x38, "Martial Arts", SportCategory.COMBAT),
    TAI_CHI(0x1F, "Tai Chi", SportCategory.COMBAT),
    HULA_HOOPING(0x59, "Hula Hooping", SportCategory.LEISURE),
    DISC_SPORTS(0x43, "Disc Sports", SportCategory.LEISURE),
    DARTS(0x5A, "Darts", SportCategory.LEISURE),
    ARCHERY(0x30, "Archery", SportCategory.LEISURE),
    HORSE_RIDING(0x1D, "Horse Riding", SportCategory.LEISURE, isGpsEnabled = true),
    KITE_FLYING(0x70, "Kite Flying", SportCategory.LEISURE),
    SWING(0x71, "Swing", SportCategory.LEISURE),
    STAIRS(0x15, "Stairs", SportCategory.LEISURE),
    FISHING(0x42, "Fishing", SportCategory.OUTDOOR_WINTER),
    HAND_CYCLING(0x96, "Hand Cycling", SportCategory.CYCLING),
    MIND_AND_BODY(0x97, "Mind & Body", SportCategory.LEISURE),
    WRESTLING(0x53, "Wrestling", SportCategory.COMBAT),
    KABADDI(0x9C, "Kabaddi", SportCategory.LEISURE),
    KARTING(0xA0, "Karting", SportCategory.CYCLING),
    BADMINTON(0x09, "Badminton", SportCategory.BALL_SPORTS),
    TABLE_TENNIS(0x0A, "Table Tennis", SportCategory.BALL_SPORTS),
    TENNIS(0x0C, "Tennis", SportCategory.BALL_SPORTS),
    BILLIARDS(0x7C, "Billiards", SportCategory.BALL_SPORTS),
    BOWLING(0x3B, "Bowling", SportCategory.BALL_SPORTS),
    VOLLEYBALL(0x49, "Volleyball", SportCategory.BALL_SPORTS),
    SHUTTLECOCK(0x20, "Shuttlecock", SportCategory.BALL_SPORTS),
    HANDBALL(0x39, "Handball", SportCategory.BALL_SPORTS),
    BASEBALL(0x3A, "Baseball", SportCategory.BALL_SPORTS),
    SOFTBALL(0x55, "Softball", SportCategory.BALL_SPORTS),
    CRICKET(0x0B, "Cricket", SportCategory.BALL_SPORTS),
    RUGBY(0x44, "Rugby", SportCategory.BALL_SPORTS),
    HOCKEY(0x1E, "Hockey", SportCategory.BALL_SPORTS),
    SQUASH(0x3C, "Squash", SportCategory.BALL_SPORTS),
    DODGEBALL(0x81, "Dodgeball", SportCategory.BALL_SPORTS),
    FOOTBALL(0x07, "Football", SportCategory.BALL_SPORTS),
    BASKETBALL(0x08, "Basketball", SportCategory.BALL_SPORTS),
    AUSTRALIAN_FOOTBALL(0x37, "Australian Football", SportCategory.BALL_SPORTS),
    GOLF(0x45, "Golf", SportCategory.BALL_SPORTS),
    PICKLEBALL(0x5B, "Pickleball", SportCategory.BALL_SPORTS),
    LACROSS(0x98, "Lacrosse", SportCategory.BALL_SPORTS),
    SHOT(0x9D, "Shot Put", SportCategory.BALL_SPORTS),
    BEACH_SOCCER(0x7D, "Beach Soccer", SportCategory.BALL_SPORTS),
    BEACH_VOLLEYBALL(0x7E, "Beach Volleyball", SportCategory.BALL_SPORTS),
    GATEBALL(0x7F, "Gateball", SportCategory.BALL_SPORTS),
    SEPAK_TAKRAW(0x80, "Sepak Takraw", SportCategory.BALL_SPORTS),
    SAILING(0x82, "Sailing", SportCategory.WATER_ICE, isGpsEnabled = true),
    SURFING(0x64, "Surfing", SportCategory.WATER_ICE),
    JET_SKIING(0x87, "Jet Skiing", SportCategory.WATER_ICE),
    SKATING(0x4C, "Skating", SportCategory.WATER_ICE),
    ICE_HOCKEY(0x24, "Ice Hockey", SportCategory.WATER_ICE),
    CURLING(0x3D, "Curling", SportCategory.WATER_ICE),
    SNOWBOARDING(0x3E, "Snowboarding", SportCategory.OUTDOOR_WINTER, isGpsEnabled = true),
    CROSS_COUNTRY_SKIING(0x6E, "Cross Country Skiing", SportCategory.OUTDOOR_WINTER, isGpsEnabled = true),
    SNOW_SPORTS(0x48, "Snow Sports", SportCategory.OUTDOOR_WINTER),
    SKIING(0x22, "Skiing", SportCategory.OUTDOOR_WINTER, isGpsEnabled = true),
    LUGE(0x8A, "Luge", SportCategory.OUTDOOR_WINTER),
    SKATEBOARDING(0x60, "Skateboarding", SportCategory.CYCLING, isGpsEnabled = true),
    ROCK_CLIMBING(0x69, "Rock Climbing", SportCategory.OUTDOOR_WINTER),
    HUNTING(0x93, "Hunting", SportCategory.OUTDOOR_WINTER),
    PARACHUTING(0x8E, "Parachuting", SportCategory.OUTDOOR_WINTER),
    AUTO_RACING(0x8F, "Auto Racing", SportCategory.CYCLING),
    PARKOUR(0x62, "Parkour", SportCategory.OUTDOOR_WINTER),
    UNKNOWN(-1, "Workout", SportCategory.FITNESS_GYM);

    /** Sports that meaningfully track distance & pace (run/walk/cycle/GPS), unlike Treadmill, Cricket, or Yoga. */
    val tracksDistance: Boolean
        get() = (category == SportCategory.RUNNING_WALKING && this != TREADMILL) ||
            category == SportCategory.CYCLING ||
            isGpsEnabled ||
            this == STAIRS

    companion object {
        private val byId = entries.associateBy { it.id }

        /** Sport for a raw watch code; [UNKNOWN] when the code is not recognised. */
        fun fromId(id: Int): CmfSport = byId[id and 0xFF] ?: UNKNOWN

        fun fromName(name: String): CmfSport = entries.firstOrNull {
            it.displayName.equals(name.trim(), ignoreCase = true) ||
                it.name.equals(name.trim().replace(' ', '_'), ignoreCase = true)
        } ?: UNKNOWN

        /** Sports offered in the picker (everything except the UNKNOWN sentinel). */
        val selectable: List<CmfSport> get() = entries.filter { it != UNKNOWN }

        val popularSports = listOf(
            OUTDOOR_RUN, OUTDOOR_WALK, OUTDOOR_CYCLE, CRICKET, FREE_TRAINING, HIIT,
            BADMINTON, YOGA, FOOTBALL, BASKETBALL, TENNIS, STRENGTH_TRAINING, HIKING, BOXING
        )
    }
}
