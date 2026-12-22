package id.my.aurely.shared

import kotlin.test.Test
import kotlin.test.assertTrue

class GreetingTest {
    @Test
    fun helloStartsWithAppName() {
        assertTrue(Greeting.hello().startsWith("Aurely"))
    }
}
