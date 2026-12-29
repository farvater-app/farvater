package libv2ray

import (
	"context"
	"crypto/sha256"
	"crypto/tls"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"math/rand/v2"
	"net"
	"net/http"
	"net/url"
	"sort"
	"strconv"
	"syscall"
	"time"
)

const galsPayload = "https://raw.githubusercontent.com/farvater-app/farvater/v1.0.35/docs/showcase-light.jpg"
const galsDigest = "245659c8ac4c2b2bee97485f0e7939420c8275e465c6f375b67d2726c35f7341"

type GalsCheck struct {
	ctx    context.Context
	cancel context.CancelFunc
}

func MakeGalsCheck() *GalsCheck {
	ctx, cancel := context.WithCancel(context.Background())
	return &GalsCheck{ctx, cancel}
}

func (g *GalsCheck) Cancel() {
	g.cancel()
}

type galsResult struct {
	Delay, Cold, Attempts, Successes, Median, Spread int64
	Verified                                       bool
	Failure                                        string
}

func galsTransport(port int64, user, password string) *http.Transport {
	proxy := &url.URL{
		Scheme: "socks5", Host: net.JoinHostPort("127.0.0.1", strconv.FormatInt(port, 10)),
		User: url.UserPassword(user, password),
	}
	return &http.Transport{
		Proxy: http.ProxyURL(proxy), DisableCompression: true, MaxIdleConns: 1,
		IdleConnTimeout: 30 * time.Second, MaxResponseHeaderBytes: 64 << 10,
	}
}

func (g *GalsCheck) Run(port int64, user, password, target string, deep, bulk bool) string {
	defer g.cancel()
	if port < 1 || port > 65535 || user == "" || password == "" ||
		(target != "https://www.gstatic.com/generate_204" && target != "https://cp.cloudflare.com/generate_204") {
		return ""
	}
	transport := galsTransport(port, user, password)
	defer transport.CloseIdleConnections()
	result := g.sample(transport, target, deep, bulk, 4*time.Second)
	if g.ctx.Err() != nil {
		return ""
	}
	out, _ := json.Marshal(result)
	return string(out)
}

func galsFailure(err error) string {
	var cert *tls.CertificateVerificationError
	var network net.Error
	switch {
	case errors.Is(err, context.Canceled):
		return "STALE"
	case errors.Is(err, context.DeadlineExceeded), errors.As(err, &network) && network.Timeout():
		return "TIMEOUT"
	case errors.As(err, &cert):
		return "TLS"
	case errors.Is(err, syscall.ECONNREFUSED):
		return "REFUSED"
	default:
		return "CONNECTION"
	}
}

func (g *GalsCheck) request(transport http.RoundTripper, target string, timeout time.Duration) (int64, string) {
	start := time.Now()
	ctx, cancel := context.WithTimeout(g.ctx, timeout)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, target, nil)
	if err != nil {
		return -1, "UNSUPPORTED"
	}
	req.Header.Set("Cache-Control", "no-cache")
	if target == galsPayload {
		req.Header.Set("Range", "bytes=0-65535")
		req.Header.Set("Accept-Encoding", "identity")
	}
	res, err := transport.RoundTrip(req)
	if err != nil {
		return -1, galsFailure(err)
	}
	defer res.Body.Close()
	if target == galsPayload {
		if res.StatusCode != 206 || res.Header.Get("Content-Range") != "bytes 0-65535/167918" || res.ContentLength != 65536 {
			return -1, "BUSY"
		}
		hash := sha256.New()
		n, err := io.Copy(hash, io.LimitReader(res.Body, 65537))
		if err != nil || n != 65536 || hex.EncodeToString(hash.Sum(nil)) != galsDigest {
			return -1, "BUSY"
		}
	} else if res.StatusCode != 204 || res.ContentLength != 0 || len(res.TransferEncoding) != 0 ||
		(res.Header.Get("Content-Length") != "" && res.Header.Get("Content-Length") != "0") {
		return -1, "BUSY"
	}
	if err := ctx.Err(); err != nil {
		return -1, galsFailure(err)
	}
	return max(1, time.Since(start).Milliseconds()), "UNKNOWN"
}

func (g *GalsCheck) sample(t http.RoundTripper, target string, deep, bulk bool, timeout time.Duration) galsResult {
	start := time.Now()
	cold, failure := g.request(t, target, timeout)
	r := galsResult{Delay: cold, Cold: cold, Attempts: 1, Failure: failure}
	if !deep && cold < 0 && (failure == "CONNECTION" || failure == "TIMEOUT") {
		wait := time.Duration(rand.IntN(201)) * time.Millisecond
		if bulk && time.Since(start)+wait > timeout/2 {
			return r
		}
		select {
		case <-g.ctx.Done():
			return r
		case <-time.After(wait):
		}
		budget := timeout
		if bulk {
			budget -= time.Since(start)
			if budget < timeout/2 {
				return r
			}
		}
		r.Attempts++
		r.Delay, r.Failure = g.request(t, target, budget)
	}
	if !deep || cold <= 0 {
		if r.Delay > 0 {
			r.Successes = 1
		}
		return r
	}
	r.Attempts, r.Delay, r.Failure = 3, -1, "BUSY"
	var times []int64
	for i := 0; i < 3 && g.ctx.Err() == nil; i++ {
		if ms, _ := g.request(t, target, timeout); ms > 0 {
			times = append(times, ms)
		}
	}
	n := len(times)
	if n == 0 || g.ctx.Err() != nil {
		return r
	}
	sort.Slice(times, func(i, j int) bool { return times[i] < times[j] })
	r.Median = (times[(n-1)/2] + times[n/2]) / 2
	r.Successes, r.Spread = int64(n), times[n-1]-times[0]
	if ms, _ := g.request(t, galsPayload, timeout); ms > 0 {
		r.Delay, r.Verified, r.Failure = r.Median, true, "UNKNOWN"
	}
	return r
}
