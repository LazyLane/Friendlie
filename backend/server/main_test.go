package main

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"testing"
	"time"
)

const (
	testPlayer = "11111111-1111-4111-8111-111111111111"
	testFriend = "22222222-2222-4222-8222-222222222222"
)

func testService(t *testing.T) *service {
	t.Helper()
	s, err := newService(filepath.Join(t.TempDir(), "state.json"))
	if err != nil {
		t.Fatal(err)
	}
	s.state.Users[testPlayer] = &user{ID: testPlayer, Username: "Player", LastSeen: time.Now().UnixMilli()}
	s.state.Users[testFriend] = &user{ID: testFriend, Username: "Friend", LastSeen: time.Now().UnixMilli()}
	s.tokens["player-token"] = credential{testPlayer, time.Now().Add(time.Hour)}
	s.tokens["friend-token"] = credential{testFriend, time.Now().Add(time.Hour)}
	return s
}

func sendRequest(t *testing.T, handler http.Handler, method, path, token, body string) *httptest.ResponseRecorder {
	t.Helper()
	request := httptest.NewRequest(method, path, bytes.NewBufferString(body))
	if token != "" {
		request.Header.Set("Authorization", "Bearer "+token)
	}
	response := httptest.NewRecorder()
	handler.ServeHTTP(response, request)
	return response
}

func TestFriendRequestCreatesMutualFriendshipOnAccept(t *testing.T) {
	oldLookup := lookupMojangProfile
	lookupMojangProfile = func(username string) (string, error) {
		if username != "Friend" {
			t.Fatalf("unexpected profile lookup: %s", username)
		}
		return testFriend, nil
	}
	t.Cleanup(func() { lookupMojangProfile = oldLookup })

	s := testService(t)
	handler := s.handler()
	response := sendRequest(t, handler, http.MethodPost, "/v1/friend-requests",
		"player-token", `{"targetId":"`+testFriend+`","username":"Friend"}`)
	if response.Code != http.StatusCreated {
		t.Fatalf("send request status = %d, body: %s", response.Code, response.Body)
	}
	var created struct {
		ID string `json:"id"`
	}
	if err := json.Unmarshal(response.Body.Bytes(), &created); err != nil || created.ID == "" {
		t.Fatalf("friend request response invalid: %s", response.Body)
	}

	response = sendRequest(t, handler, http.MethodGet, "/v1/friend-requests/incoming",
		"friend-token", "")
	if response.Code != http.StatusOK || !bytes.Contains(response.Body.Bytes(), []byte(`"username":"Player"`)) {
		t.Fatalf("incoming request missing requester profile: %s", response.Body)
	}
	response = sendRequest(t, handler, http.MethodPost,
		"/v1/friend-requests/"+created.ID+"/respond", "friend-token", `{"accept":true}`)
	if response.Code != http.StatusOK {
		t.Fatalf("accept status = %d, body: %s", response.Code, response.Body)
	}

	response = sendRequest(t, handler, http.MethodGet, "/v1/friends", "player-token", "")
	if response.Code != http.StatusOK || !bytes.Contains(response.Body.Bytes(), []byte(testFriend)) {
		t.Fatalf("requester did not receive the accepted friend: %s", response.Body)
	}
	response = sendRequest(t, handler, http.MethodGet, "/v1/friends", "friend-token", "")
	if response.Code != http.StatusOK || !bytes.Contains(response.Body.Bytes(), []byte(testPlayer)) {
		t.Fatalf("acceptor did not receive the accepted friend: %s", response.Body)
	}
}

func TestUnauthenticatedFriendListIsRejected(t *testing.T) {
	response := sendRequest(t, testService(t).handler(), http.MethodGet, "/v1/friends", "", "")
	if response.Code != http.StatusUnauthorized {
		t.Fatalf("unauthenticated request status = %d", response.Code)
	}
}

func TestLoginUsesSingleUseMojangSessionChallenge(t *testing.T) {
	oldCheck := checkMojangSession
	checkMojangSession = func(username, serverID string) (string, error) {
		if username != "Player" || len(serverID) != 40 {
			t.Fatalf("unexpected Mojang session check: %s %q", username, serverID)
		}
		return testPlayer, nil
	}
	t.Cleanup(func() { checkMojangSession = oldCheck })

	s, err := newService(filepath.Join(t.TempDir(), "state.json"))
	if err != nil {
		t.Fatal(err)
	}
	handler := s.handler()
	response := sendRequest(t, handler, http.MethodPost, "/v1/auth/challenge", "",
		`{"id":"`+testPlayer+`","username":"Player"}`)
	if response.Code != http.StatusOK {
		t.Fatalf("challenge status = %d, body: %s", response.Code, response.Body)
	}
	var challengeResponse struct {
		ServerID string `json:"serverId"`
	}
	if err := json.Unmarshal(response.Body.Bytes(), &challengeResponse); err != nil ||
		challengeResponse.ServerID == "" {
		t.Fatalf("challenge response invalid: %s", response.Body)
	}
	proof := `{"id":"` + testPlayer + `","username":"Player","serverId":"` +
		challengeResponse.ServerID + `"}`
	response = sendRequest(t, handler, http.MethodPost, "/v1/auth/verify", "", proof)
	if response.Code != http.StatusOK || !bytes.Contains(response.Body.Bytes(), []byte(`"token"`)) {
		t.Fatalf("verify status = %d, body: %s", response.Code, response.Body)
	}
	response = sendRequest(t, handler, http.MethodPost, "/v1/auth/verify", "", proof)
	if response.Code != http.StatusUnauthorized {
		t.Fatalf("replayed proof status = %d", response.Code)
	}
}

func TestHostedEndpointsMustBeConnectableHostPorts(t *testing.T) {
	for _, test := range []struct {
		value string
		valid bool
	}{
		{"example.org:25565", true},
		{"[2001:db8::1]:25565", true},
		{"localhost:0", false},
		{"localhost:notaport", false},
		{"example.org:123junk", false},
		{"example.org:+80", false},
		{"localhost", false},
	} {
		if got := validEndpoint(test.value); got != test.valid {
			t.Errorf("validEndpoint(%q) = %v, want %v", test.value, got, test.valid)
		}
	}
}

func TestStatePersistsAccountsAndFriendRequests(t *testing.T) {
	path := filepath.Join(t.TempDir(), "state.json")
	s, err := newService(path)
	if err != nil {
		t.Fatal(err)
	}
	s.state.Users[testPlayer] = &user{ID: testPlayer, Username: "Player"}
	s.state.Requests["request-1"] = &friendRequest{
		ID: "request-1", From: testPlayer, To: testFriend, Username: "Friend",
	}
	if err := s.saveLocked(); err != nil {
		t.Fatal(err)
	}
	loaded, err := newService(path)
	if err != nil {
		t.Fatal(err)
	}
	if loaded.state.Users[testPlayer] == nil || loaded.state.Requests["request-1"] == nil {
		t.Fatal("account or request was not persisted")
	}
}

func TestHostedWorldWarpIsDeliveredOnlyToSelectedFriend(t *testing.T) {
	s := testService(t)
	s.state.Users[testPlayer].Friends = []string{testFriend}
	s.state.Users[testFriend].Friends = []string{testPlayer}
	handler := s.handler()

	response := sendRequest(t, handler, http.MethodPost, "/v1/hosted-sessions", "player-token",
		`{"endpoint":"example.org:25565","allowedPlayers":["`+testFriend+`"]}`)
	if response.Code != http.StatusCreated {
		t.Fatalf("register hosted session status = %d, body: %s", response.Code, response.Body)
	}
	var hosted struct {
		Target warpEvent `json:"target"`
	}
	if err := json.Unmarshal(response.Body.Bytes(), &hosted); err != nil || hosted.Target.Token == "" {
		t.Fatalf("hosted session response invalid: %s", response.Body)
	}

	body, _ := json.Marshal(hosted.Target)
	response = sendRequest(t, handler, http.MethodPost, "/v1/party/warp", "player-token",
		string(body))
	if response.Code != http.StatusOK {
		t.Fatalf("broadcast hosted-world warp status = %d, body: %s", response.Code, response.Body)
	}
	response = sendRequest(t, handler, http.MethodGet, "/v1/events", "friend-token", "")
	if response.Code != http.StatusOK || !bytes.Contains(response.Body.Bytes(), []byte("example.org:25565")) {
		t.Fatalf("selected friend did not receive the world destination: %s", response.Body)
	}
}

func TestPartyInviteExpiresAfterFiveMinutes(t *testing.T) {
	s := testService(t)
	s.state.Users[testPlayer].Friends = []string{testFriend}
	s.state.Users[testFriend].Friends = []string{testPlayer}
	handler := s.handler()
	response := sendRequest(t, handler, http.MethodPost, "/v1/party", "player-token", `{}`)
	if response.Code != http.StatusCreated {
		t.Fatalf("create party status = %d, body: %s", response.Code, response.Body)
	}
	response = sendRequest(t, handler, http.MethodPost, "/v1/party/invites", "player-token",
		`{"targetId":"`+testFriend+`"}`)
	if response.Code != http.StatusCreated {
		t.Fatalf("send party invite status = %d, body: %s", response.Code, response.Body)
	}
	for _, invite := range s.state.Invites {
		remaining := invite.ExpiresAt - time.Now().UnixMilli()
		if remaining <= 0 || remaining > inviteTTL.Milliseconds() {
			t.Fatalf("party invite expiry is %d ms, want <= %d ms", remaining, inviteTTL.Milliseconds())
		}
		invite.ExpiresAt = time.Now().Add(-time.Second).UnixMilli()
	}
	response = sendRequest(t, handler, http.MethodGet, "/v1/party/invites", "friend-token", "")
	if response.Code != http.StatusOK || !bytes.Contains(response.Body.Bytes(), []byte(`"invites":[]`)) {
		t.Fatalf("expired invite was not removed: %s", response.Body)
	}
}
