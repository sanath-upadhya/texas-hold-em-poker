package io.github.sanathupadhya.chat;

import java.util.UUID;

/**
 * Who may write in a room: the app decides (seated at a table, member of a group, ...). Without
 * this bean every signed-in account may write in every room. Reading is the app's to allow too,
 * since it delivers the messages.
 */
@FunctionalInterface
public interface ChatRoomAccess {

    /**
     * Throws if the player may not write in the room now, with the message to show them (usually
     * web-basics' {@code NotAllowedException}).
     */
    void checkCanWrite(String room, UUID userId);
}
