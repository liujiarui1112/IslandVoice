package cn.xianjian.islandvoice.server;

import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** A choice belongs to one running match only. Public voice has no presets.
 * A death can temporarily override the current match choice. */
final class SpeechChoice {
    private int normal=TEAM_ONLY;
    private boolean ghost;
    private Room last;
    void enter(Room next) {
        if(next.scope()==OFF)return;
        boolean same=next.sameMatch(last)&&next.side().equals(last.side());
        if(!same)normal=TEAM_ONLY;
        if(!same||!next.fallen())ghost=false;
        last=next;
    }
    int active(Room room){
        if(room==null||room.scope()!=TEAM)return TEAM_ONLY;
        return room.fallen()&&ghost?GHOST:normal;
    }
    boolean select(Room room,int mode) {
        if(room==null||room.scope()!=TEAM||!room.equals(last)||!room.allows(mode))return false;
        ghost=mode==GHOST;
        if(!ghost)normal=mode;
        return true;
    }
}
