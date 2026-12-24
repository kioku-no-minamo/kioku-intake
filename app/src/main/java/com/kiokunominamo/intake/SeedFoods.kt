package com.kiokunominamo.intake

/**
 * Built-in foods with stable [Food.builtInKey] values and Chinese fallback text.
 *
 * The fallback names and serving descriptions match the zh entries in L.kt, and each
 * [Nutrition] is per that serving; sodium is in milligrams per serving. Values are rounded,
 * approximate references for common
 * foods and drinks; they vary with brand, recipe, edible portion and cooking method,
 * and are not medical advice. [Food.id] is 0 on every seed; the repository assigns
 * database ids.
 */
object SeedFoods {
    val all: List<Food> = listOf(
        Food(
            builtInKey = "rice",
            name = "米饭",
            serving = "1 碗（150 g）",
            unit = Nutrition(kcal = 174.0, proteinG = 3.9, carbsG = 38.4, fatG = 0.5, sodiumMg = 2.0)
        ),
        Food(
            builtInKey = "egg",
            name = "鸡蛋",
            serving = "1 个（50 g）",
            unit = Nutrition(kcal = 70.0, proteinG = 6.3, carbsG = 0.4, fatG = 4.8, sodiumMg = 71.0)
        ),
        Food(
            builtInKey = "oats",
            name = "燕麦片",
            serving = "40 g（干重）",
            unit = Nutrition(kcal = 150.0, proteinG = 5.0, carbsG = 26.0, fatG = 2.8, sodiumMg = 2.0)
        ),
        Food(
            builtInKey = "bread",
            name = "全麦面包",
            serving = "1 片（35 g）",
            unit = Nutrition(kcal = 84.0, proteinG = 3.2, carbsG = 15.3, fatG = 1.1, sodiumMg = 140.0)
        ),
        Food(
            builtInKey = "milk",
            name = "牛奶",
            serving = "1 杯（250 ml）",
            unit = Nutrition(kcal = 157.0, proteinG = 8.0, carbsG = 12.0, fatG = 8.5, sodiumMg = 108.0)
        ),
        Food(
            builtInKey = "soy_milk",
            name = "无糖豆浆",
            serving = "1 杯（300 ml）",
            unit = Nutrition(kcal = 96.0, proteinG = 8.4, carbsG = 4.8, fatG = 4.8, sodiumMg = 12.0)
        ),
        Food(
            builtInKey = "chicken_breast",
            name = "鸡胸肉",
            serving = "100 g（熟重）",
            unit = Nutrition(kcal = 156.0, proteinG = 31.0, carbsG = 0.0, fatG = 3.6, sodiumMg = 74.0)
        ),
        Food(
            builtInKey = "salmon",
            name = "三文鱼",
            serving = "100 g",
            unit = Nutrition(kcal = 206.0, proteinG = 22.0, carbsG = 0.0, fatG = 13.0, sodiumMg = 59.0)
        ),
        Food(
            builtInKey = "beef",
            name = "瘦牛肉",
            serving = "100 g",
            unit = Nutrition(kcal = 212.0, proteinG = 26.0, carbsG = 0.0, fatG = 12.0, sodiumMg = 72.0)
        ),
        Food(
            builtInKey = "tofu",
            name = "豆腐",
            serving = "100 g",
            unit = Nutrition(kcal = 81.0, proteinG = 8.0, carbsG = 2.0, fatG = 4.5, sodiumMg = 10.0)
        ),
        Food(
            builtInKey = "broccoli",
            name = "西兰花",
            serving = "100 g",
            unit = Nutrition(kcal = 36.0, proteinG = 2.8, carbsG = 5.3, fatG = 0.4, sodiumMg = 33.0)
        ),
        Food(
            builtInKey = "tomato",
            name = "番茄",
            serving = "1 个（150 g）",
            unit = Nutrition(kcal = 31.0, proteinG = 1.3, carbsG = 5.8, fatG = 0.3, sodiumMg = 8.0)
        ),
        Food(
            builtInKey = "apple",
            name = "苹果",
            serving = "1 个（180 g）",
            unit = Nutrition(kcal = 93.0, proteinG = 0.5, carbsG = 22.0, fatG = 0.3, sodiumMg = 2.0)
        ),
        Food(
            builtInKey = "banana",
            name = "香蕉",
            serving = "1 根（120 g）",
            unit = Nutrition(kcal = 107.0, proteinG = 1.3, carbsG = 24.5, fatG = 0.4, sodiumMg = 1.0)
        ),
        Food(
            builtInKey = "orange",
            name = "橙子",
            serving = "1 个（180 g）",
            unit = Nutrition(kcal = 85.0, proteinG = 1.6, carbsG = 19.0, fatG = 0.3, sodiumMg = 1.0)
        ),
        Food(
            builtInKey = "potato",
            name = "土豆",
            serving = "150 g（熟重）",
            unit = Nutrition(kcal = 113.0, proteinG = 2.9, carbsG = 25.0, fatG = 0.2, sodiumMg = 9.0)
        ),
        Food(
            builtInKey = "sweet_potato",
            name = "红薯",
            serving = "150 g（熟重）",
            unit = Nutrition(kcal = 122.0, proteinG = 2.0, carbsG = 28.0, fatG = 0.2, sodiumMg = 54.0)
        ),
        Food(
            builtInKey = "noodles",
            name = "面条",
            serving = "200 g（熟重）",
            unit = Nutrition(kcal = 274.0, proteinG = 9.0, carbsG = 56.0, fatG = 1.5, sodiumMg = 10.0)
        ),
        Food(
            builtInKey = "congee",
            name = "白粥",
            serving = "1 碗（250 g）",
            unit = Nutrition(kcal = 112.0, proteinG = 2.3, carbsG = 25.0, fatG = 0.3, sodiumMg = 2.0)
        ),
        Food(
            builtInKey = "yogurt",
            name = "原味酸奶",
            serving = "1 杯（150 g）",
            unit = Nutrition(kcal = 92.0, proteinG = 5.0, carbsG = 7.0, fatG = 4.8, sodiumMg = 60.0)
        ),
        Food(
            builtInKey = "peanuts",
            name = "花生",
            serving = "30 g",
            unit = Nutrition(kcal = 183.0, proteinG = 7.7, carbsG = 4.2, fatG = 15.0, sodiumMg = 5.0)
        ),
        Food(
            builtInKey = "walnuts",
            name = "核桃",
            serving = "30 g",
            unit = Nutrition(kcal = 196.0, proteinG = 4.6, carbsG = 1.8, fatG = 19.6, sodiumMg = 1.0)
        ),
        Food(
            builtInKey = "olive_oil",
            name = "橄榄油",
            serving = "1 汤匙（15 g）",
            unit = Nutrition(kcal = 135.0, proteinG = 0.0, carbsG = 0.0, fatG = 15.0, sodiumMg = 0.0)
        ),
        Food(
            builtInKey = "latte",
            name = "拿铁咖啡",
            serving = "1 杯（300 ml）",
            unit = Nutrition(kcal = 133.0, proteinG = 7.0, carbsG = 10.5, fatG = 7.0, sodiumMg = 110.0)
        )
    )

    /** The same foods indexed by [Food.builtInKey], for lookup and seeding. */
    val byKey: Map<String, Food> = all.associateBy { it.builtInKey!! }
}
