package org.example;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class CommandRunnerTest {
    @Test
    void capturesOutputAndRejectsNonzeroExit() {
        CommandRunner runner = new CommandRunner(Duration.ofSeconds(5));
        assertEquals("ok", runner.run(command("ok")));
        assertEquals(502, assertThrows(ResponseStatusException.class,
                () -> runner.run(command("fail"))).getStatusCode().value());
    }

    @Test
    void killsHungCommandWithinDeadline() {
        CommandRunner runner = new CommandRunner(Duration.ofMillis(200));
        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertEquals(504, assertThrows(ResponseStatusException.class,
                        () -> runner.run(command("hang"))).getStatusCode().value()));
    }

    @Test
    void drainsFullPipesAndRejectsExcessiveOutput() {
        CommandRunner runner = new CommandRunner(Duration.ofSeconds(5));
        assertEquals(502, assertThrows(ResponseStatusException.class,
                () -> runner.run(command("large"))).getStatusCode().value());
    }

    @Test
    void missingExecutableIsAnUpstreamFailure() {
        assertEquals(502, assertThrows(ResponseStatusException.class,
                () -> new CommandRunner().run("nonexistent-printer-command-843729")).getStatusCode().value());
    }

    private static String[] command(String mode) {
        return new String[]{Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), Child.class.getName(), mode};
    }

    public static class Child {
        public static void main(String[] args) throws Exception {
            switch (args[0]) {
                case "ok" -> System.out.println("ok");
                case "fail" -> System.exit(7);
                case "hang" -> Thread.sleep(60_000);
                case "large" -> System.out.write(new byte[2 * 1024 * 1024]);
                default -> throw new IllegalArgumentException();
            }
        }
    }
}
