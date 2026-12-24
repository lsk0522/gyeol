package io.github.lsk0522.gyeol.core.edit

/** Which of the people were most likely not meant to be in the photo: much smaller than the largest, or tiny. */
fun bystanders(people: List<Person>): List<Int> {
    val largest = people.maxOfOrNull { it.size } ?: return emptyList()
    return people.indices.filter { people[it].size < largest * 0.35f || people[it].size < 0.008f }
}

/** Takes the person with this place among [people] out of the photo. */
fun eraseOf(people: List<Person>, number: Int): Repair.Erase {
    val all = people[number].all
    var most = 0
    // Somewhere well inside, to mark the repair there.
    val soft = all.blurred(maxOf(all.width, all.height) / 60f)
    for (i in soft.values.indices) if (soft.values[i] > soft.values[most]) most = i
    val place = Point.at((most % all.width + 0.5f) / all.width, (most / all.width + 0.5f) / all.height)
    return Repair.Erase(listOf(Stroke(listOf(place), radius = 5)), Shape.Person(number))
}
