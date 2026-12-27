package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Which quest board a block shows. */
public class BoardSettings extends BlockSettings {

    /** The id of the board; blank shows nothing. */
    @JsonProperty
    private String board = "";

    public String getBoard() { return board; }
    public void setBoard(String board) { this.board = text("the board", board, MAX_MESSAGE).trim(); }
}
