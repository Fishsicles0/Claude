package com.evadenetwork.discord;

import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.build.CommandData;
import github.scarsz.discordsrv.dependencies.jda.api.utils.data.DataObject;

/**
 * 1.8.0: a slash command that Discord only shows to people who can time members out (Staff, Admin, Owner). JDA 4.4 is older
 * than that Discord setting, so it's added to the data by hand. The command still checks the person's role when it runs.
 * Owners can change who sees a command in Server Settings > Integrations.
 */
final class StaffCommand extends CommandData {
    static final String TIME_OUT_MEMBERS = String.valueOf(1L << 40);

    StaffCommand(String name, String description) {
        super(name, description);
    }

    @Override
    public DataObject toData() {
        return super.toData().put("default_member_permissions", TIME_OUT_MEMBERS);
    }
}
