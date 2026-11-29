package com.kraat.lostfilmnewtv.tvchannel

class NoOpChannelLogger : ChannelLogger {
    override fun d(tag: String, message: String) {}
    override fun w(tag: String, message: String) {}
    override fun e(tag: String, message: String, error: Throwable?) {}
}
