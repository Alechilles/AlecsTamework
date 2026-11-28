package com.alechilles.alecstamework.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.CommandSender;
import com.hypixel.hytale.server.core.command.system.ParseResult;
import com.hypixel.hytale.server.core.command.system.ParserContext;
import com.hypixel.hytale.server.core.command.system.Tokenizer;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.arguments.system.OptionalArg;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import com.hypixel.hytale.server.core.command.system.basecommands.CommandBase;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** {@code --attachment} keeps every slot:value pair the player typed; the engine's parser dropped all but one. */
class TameworkNpcSpawnTamedAttachmentTest {
    @Test
    void everyPairOfAListIsKept() {
        Map<String, String> both = Map.of("base", "2001", "fluff", "2002");

        assertEquals(both, parse("--attachment=base:2001,fluff:2002"));
        assertEquals(both, parse("--attachment=base:2001, fluff:2002"));
        assertEquals(both, parse("--attachment=\"base:2001,fluff:2002\""));
        assertEquals(Map.of("base", "2001"), parse("--attachment=base:2001"));
    }

    @Test
    void aMalformedPairRefusesTheWholeList() {
        assertNull(parse("--attachment=base:2001,fluff"));
        assertNull(parse("--attachment=base:2001,"));
        assertNull(parse("--attachment=:2001"));
    }

    private static Map<String, String> parse(String option) {
        ProbeCommand command = new ProbeCommand();
        command.setOwner(() -> "Alechilles:Alec's Tamework!");
        command.completeRegistration();
        ParseResult result = new ParseResult();
        String input = "probe " + option;
        var future = command.acceptCall(new SilentSender(),
                ParserContext.of(Tokenizer.parseArguments(input, result), input, result), result);
        if (future != null) {
            future.join();
        }
        assertFalse(result.failed(), input);
        return TameworkNpcSpawnTamedCommand.parseAttachments(command.entries);
    }

    /** Runs the option through the engine's parser without the running server the real command needs. */
    private static final class ProbeCommand extends CommandBase {
        private final OptionalArg<List<String>> option = withListOptionalArg("attachment", "Attachments.", ArgTypes.STRING);
        private List<String> entries;

        private ProbeCommand() { super("probe", "Probe."); requirePermission("probe"); }
        @Override protected void executeSync(CommandContext context) { entries = option.get(context); }
    }

    private static final class SilentSender implements CommandSender {
        @Override public String getUsername() { return "Command test"; }
        @Override public UUID getUuid() { return new UUID(0, 1); }
        @Override public boolean hasPermission(String permission) { return true; }
        @Override public boolean hasPermission(String permission, boolean defaultValue) { return true; }
        @Override public void sendMessage(Message message) { }
    }
}
