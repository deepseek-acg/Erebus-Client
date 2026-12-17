package dev.erebus.client.terminal;

import java.util.List;

/** One terminal command: its name, what it takes, what it does, and how its arguments complete. */
public final class Command {
    public interface Run {
        void run(Args args, Terminal.Out out);
    }

    /** Completions for the arguments typed so far ({@code rest}: everything after the command and its space). */
    public interface Complete {
        List<String> complete(String rest);
    }

    public final String name;
    public final List<String> aliases;
    /** The arguments, as shown after the name: "&lt;module&gt; [setting]". */
    public final String args;
    public final String description;
    /** Longer help, shown by "help &lt;command&gt;"; may be empty. */
    public final String details;
    /** Hidden commands run by name but are left out of help, completion and spelling suggestions. */
    public final boolean hidden;
    final Run run;
    final Complete complete;

    Command(String name, List<String> aliases, String args, String description, String details, Run run, Complete complete,
            boolean hidden) {
        this.name = name;
        this.aliases = aliases;
        this.args = args;
        this.description = description;
        this.details = details;
        this.run = run;
        this.complete = complete;
        this.hidden = hidden;
    }

    public String usage() {
        return args.isEmpty() ? name : name + " " + args;
    }
}
