package com.fongmi.android.tv.event;

import com.fongmi.tv.core.TvCore;
public final class ActionEvent {

    public static final String STOP = TvCore.options().applicationId().concat(".stop");
    public static final String PREV = TvCore.options().applicationId().concat(".prev");
    public static final String NEXT = TvCore.options().applicationId().concat(".next");
    public static final String PLAY = TvCore.options().applicationId().concat(".play");
    public static final String PAUSE = TvCore.options().applicationId().concat(".pause");
    public static final String AUDIO = TvCore.options().applicationId().concat(".audio");
    public static final String REPEAT = TvCore.options().applicationId().concat(".repeat");
    public static final String REPLAY = TvCore.options().applicationId().concat(".replay");

}
