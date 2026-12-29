package libv2ray

import (
	"context"
	"io"
	"net/http"
	"strings"
	"testing"
	"time"
)

type galsRoundTrip func(*http.Request) (*http.Response, error)

func (f galsRoundTrip) RoundTrip(req *http.Request) (*http.Response, error) {
	return f(req)
}

func TestMobileGalsCheck(t *testing.T) {
	g := MakeGalsCheck()
	defer g.Cancel()
	const target = "https://www.gstatic.com/generate_204"
	tr := galsTransport(4567, "test", "fixture")
	req, _ := http.NewRequest("GET", target, nil)
	p, err := tr.Proxy(req)
	if err != nil || p == nil || p.Scheme != "socks5" || p.Host != "127.0.0.1:4567" || p.User.Username() != "test" {
		t.Fatal("proxy")
	}
	code, calls := 204, 0
	mock := galsRoundTrip(func(req *http.Request) (*http.Response, error) {
		calls++
		if req.URL.String() == galsPayload && req.Header.Get("Range") != "bytes=0-65535" {
			t.Fatal("missing range")
		}
		return &http.Response{StatusCode: code, Body: io.NopCloser(strings.NewReader(""))}, nil
	})
	if r := g.sample(mock, target, false, true, time.Second); r.Delay < 1 || r.Successes != 1 {
		t.Fatal(r)
	}
	for _, code = range []int{200, 302, 429, 503} {
		calls = 0
		if r := g.sample(mock, target, false, true, time.Second); r.Delay > 0 || calls != 1 || r.Failure != "BUSY" {
			t.Fatal(r)
		}
	}
	code, calls = 204, 0
	if r := g.sample(mock, target, true, false, time.Second); r.Delay > 0 || r.Verified || calls != 5 || r.Successes != 3 {
		t.Fatal(r)
	}
	calls = 0
	slow := galsRoundTrip(func(req *http.Request) (*http.Response, error) {
		calls++
		<-req.Context().Done()
		return nil, req.Context().Err()
	})
	if r := g.sample(slow, target, false, true, time.Millisecond); calls != 1 || r.Failure != "TIMEOUT" {
		t.Fatal(r)
	}
	g.Cancel()
	if _, reason := g.request(slow, target, time.Second); reason != "STALE" || g.ctx.Err() != context.Canceled {
		t.Fatal(reason)
	}
}
