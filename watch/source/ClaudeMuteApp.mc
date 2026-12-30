import Toybox.Application;
import Toybox.Communications;
import Toybox.Graphics;
import Toybox.Lang;
import Toybox.System;
import Toybox.Timer;
import Toybox.WatchUi;

class ClaudeMuteApp extends Application.AppBase {
    function initialize() {
        AppBase.initialize();
    }

    function getInitialView() {
        var view = new MuteView();
        return [view, new MuteDelegate(view)];
    }
}

// One screen: live or muted. START or a tap switches. BACK leaves the app, the call goes on.
// There is deliberately no way to end the call from here.
class MuteView extends WatchUi.View {
    private const BASE = "http://127.0.0.1:8737/";
    private const GREEN = 0x2EE59D;
    private const RED = 0xFF5A52;
    private const ORANGE = 0xD97757;
    private const GREY = 0x8A8A8E;

    private var _state = "wait";
    private var _busy = false;
    private var _busyTicks = 0;
    private var _next as String or Null = null; // a press made while a request was out
    private var _sending = false;
    private var _starting = 0; // polls left while waiting for a call to appear
    private var _timer = new Timer.Timer();

    function initialize() {
        View.initialize();
    }

    function onShow() {
        reset();
        ask("state");
        _timer.start(method(:poll), 2000, true);
    }

    function onHide() {
        _timer.stop();
        reset();
    }

    // drop anything still in flight, so an unanswered request can never block the app
    private function reset() as Void {
        Communications.cancelAllRequests();
        _busy = false;
        _busyTicks = 0;
        _next = null;
        _sending = false;
    }

    function poll() as Void {
        if (_starting > 0) {
            _starting -= 1;
        }
        if (_busy) {
            _busyTicks += 1;
            if (_busyTicks < 4) {
                return;
            }
            reset();
            _starting = 0; // the start may never have arrived, so allow another press
            _state = "timeout";
            WatchUi.requestUpdate();
        }
        ask("state");
    }

    function toggle() as Void {
        var wanted = "state";
        if (_state.equals("live")) {
            wanted = "mute";
        } else if (_state.equals("muted")) {
            wanted = "unmute";
        } else if (_state.equals("nocall") && _starting == 0) {
            wanted = "start";
            _starting = 30; // about a minute, enough to unlock the phone
        }
        _sending = !wanted.equals("state");
        if (_busy) {
            _next = wanted;
        } else {
            ask(wanted);
        }
        WatchUi.requestUpdate();
    }

    private function ask(path as String) as Void {
        _busy = true;
        _busyTicks = 0;
        Communications.makeWebRequest(
            BASE + path,
            { "key" => Key.VALUE },
            {
                :method => Communications.HTTP_REQUEST_METHOD_GET,
                :responseType => Communications.HTTP_RESPONSE_CONTENT_TYPE_JSON
            },
            method(:onReply)
        );
    }

    function onReply(code as Number, data as Dictionary or String or Null) as Void {
        if (code == Communications.REQUEST_CANCELLED) {
            return; // our own cancel, not a fault
        }
        _busy = false;
        if (code == 200 && data instanceof Dictionary) {
            _state = data["state"] as String;
            if (_state.equals("starting")) {
                _state = "nocall";
            } else if (!_state.equals("nocall")) {
                _starting = 0;
            }
        } else {
            _state = "error " + code;
        }
        var next = _next;
        _next = null;
        if (next != null) {
            ask(next);
        } else {
            _sending = false;
        }
        WatchUi.requestUpdate();
    }

    function onUpdate(dc as Graphics.Dc) as Void {
        var colour = GREY;
        var title = "Connecting";
        var hint = "";
        var muted = false;
        var inCall = false;
        if (_state.equals("live")) {
            colour = GREEN;
            title = "Live";
            hint = "press to mute";
            inCall = true;
        } else if (_state.equals("muted")) {
            colour = RED;
            title = "Muted";
            hint = "press to unmute";
            muted = true;
            inCall = true;
        } else if (_state.equals("nocall")) {
            colour = ORANGE;
            title = _starting > 0 ? "Starting" : "No call";
            hint = _starting > 0 ? "unlock if asked" : "press to start";
        } else if (_state.equals("nostart")) {
            title = "Check phone";
            hint = "Wake Word access";
        } else if (_state.equals("noaccess")) {
            title = "Check phone";
            hint = "notification access";
        } else if (!_state.equals("wait")) {
            title = "No phone";
            hint = _state;
        }

        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();
        dc.setAntiAlias(true);
        var x = dc.getWidth() / 2;
        var y = dc.getHeight() / 2;

        // outer ring in the state colour, with a white mark beside the START button
        dc.setColor(colour, Graphics.COLOR_TRANSPARENT);
        dc.setPenWidth(10);
        dc.drawCircle(x, y, x - 8);
        if (inCall) {
            dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
            dc.drawArc(x, y, x - 8, Graphics.ARC_COUNTER_CLOCKWISE, 22, 38);
        }

        // round button with a microphone
        dc.setColor(_sending ? GREY : colour, Graphics.COLOR_TRANSPARENT);
        dc.fillCircle(x, y - 30, 84);
        dc.setColor(Graphics.COLOR_BLACK, Graphics.COLOR_TRANSPARENT);
        dc.fillRoundedRectangle(x - 19, y - 82, 38, 68, 19);
        dc.setPenWidth(8);
        dc.drawArc(x, y - 36, 33, Graphics.ARC_COUNTER_CLOCKWISE, 180, 0);
        dc.drawLine(x, y - 3, x, y + 16);
        dc.drawLine(x - 18, y + 16, x + 18, y + 16);
        if (muted) {
            dc.setColor(_sending ? GREY : colour, Graphics.COLOR_TRANSPARENT);
            dc.setPenWidth(20);
            dc.drawLine(x - 46, y - 76, x + 46, y + 16);
            dc.setColor(Graphics.COLOR_BLACK, Graphics.COLOR_TRANSPARENT);
            dc.setPenWidth(9);
            dc.drawLine(x - 46, y - 76, x + 46, y + 16);
        }

        var centred = Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER;
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(x, y + 90, Graphics.FONT_MEDIUM, title, centred);
        dc.setColor(GREY, Graphics.COLOR_TRANSPARENT);
        dc.drawText(x, y + 134, Graphics.FONT_XTINY, _sending ? "sending" : hint, centred);
    }
}

class MuteDelegate extends WatchUi.BehaviorDelegate {
    private var _view as MuteView;

    function initialize(view as MuteView) {
        BehaviorDelegate.initialize();
        _view = view;
    }

    function onSelect() {
        _view.toggle();
        return true;
    }
}
