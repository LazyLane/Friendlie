package main

import (
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	presenceTTL = 90 * time.Second
	inviteTTL   = 5 * time.Minute
	tokenTTL    = 24 * time.Hour
)

type user struct {
	ID       string   `json:"id"`
	Username string   `json:"username"`
	Friends  []string `json:"friends"`
	LastSeen int64    `json:"lastSeen"`
}

var lookupMojangProfile = mojangProfile
var checkMojangSession = mojangHasJoined

type friendRequest struct {
	ID       string `json:"id"`
	From     string `json:"from"`
	To       string `json:"to"`
	Username string `json:"username"`
}

type party struct {
	ID      string   `json:"id"`
	Leader  string   `json:"leader"`
	Members []string `json:"members"`
}

type partyInvite struct {
	ID        string `json:"id"`
	PartyID   string `json:"partyId"`
	From      string `json:"from"`
	To        string `json:"to"`
	ExpiresAt int64  `json:"expiresAt"`
}

type warpEvent struct {
	Endpoint  string `json:"endpoint"`
	Token     string `json:"token,omitempty"`
	CreatedAt int64  `json:"createdAt"`
}

type hostedSession struct {
	Host    string    `json:"host"`
	Target  warpEvent `json:"target"`
	Allowed []string  `json:"allowed"`
}

type diskState struct {
	Users         map[string]*user          `json:"users"`
	Requests      map[string]*friendRequest `json:"requests"`
	Parties       map[string]*party         `json:"parties"`
	MemberParty   map[string]string         `json:"memberParty"`
	Invites       map[string]*partyInvite   `json:"invites"`
	HostedSession map[string]*hostedSession `json:"hostedSessions"`
}

type credential struct {
	PlayerID string
	Expires  time.Time
}

type challenge struct {
	PlayerID string
	Username string
	Expires  time.Time
}

type service struct {
	mu         sync.Mutex
	path       string
	state      diskState
	tokens     map[string]credential
	challenges map[string]challenge
	warps      map[string][]warpEvent
}

func newService(path string) (*service, error) {
	s := &service{
		path: path,
		state: diskState{
			Users:         make(map[string]*user),
			Requests:      make(map[string]*friendRequest),
			Parties:       make(map[string]*party),
			MemberParty:   make(map[string]string),
			Invites:       make(map[string]*partyInvite),
			HostedSession: make(map[string]*hostedSession),
		},
		tokens:     make(map[string]credential),
		challenges: make(map[string]challenge),
		warps:      make(map[string][]warpEvent),
	}
	data, err := os.ReadFile(path)
	if err != nil && !errors.Is(err, os.ErrNotExist) {
		return nil, err
	}
	if err == nil {
		if err := json.Unmarshal(data, &s.state); err != nil {
			return nil, fmt.Errorf("read state file: %w", err)
		}
		s.fillNilMaps()
	}
	return s, nil
}

func (s *service) fillNilMaps() {
	if s.state.Users == nil {
		s.state.Users = make(map[string]*user)
	}
	if s.state.Requests == nil {
		s.state.Requests = make(map[string]*friendRequest)
	}
	if s.state.Parties == nil {
		s.state.Parties = make(map[string]*party)
	}
	if s.state.MemberParty == nil {
		s.state.MemberParty = make(map[string]string)
	}
	if s.state.Invites == nil {
		s.state.Invites = make(map[string]*partyInvite)
	}
	if s.state.HostedSession == nil {
		s.state.HostedSession = make(map[string]*hostedSession)
	}
}

func (s *service) saveLocked() error {
	if err := os.MkdirAll(filepath.Dir(s.path), 0700); err != nil {
		return err
	}
	data, err := json.MarshalIndent(s.state, "", "  ")
	if err != nil {
		return err
	}
	tmp := s.path + ".tmp"
	if err := os.WriteFile(tmp, data, 0600); err != nil {
		return err
	}
	return os.Rename(tmp, s.path)
}

func randomID() (string, error) {
	var bytes [32]byte
	if _, err := rand.Read(bytes[:]); err != nil {
		return "", err
	}
	return hex.EncodeToString(bytes[:]), nil
}

func randomServerID() (string, error) {
	var bytes [20]byte
	if _, err := rand.Read(bytes[:]); err != nil {
		return "", err
	}
	return hex.EncodeToString(bytes[:]), nil
}

func validUUID(value string) bool {
	if len(value) != 36 {
		return false
	}
	compact := strings.ReplaceAll(value, "-", "")
	_, err := hex.DecodeString(compact)
	return err == nil && strings.Count(value, "-") == 4
}

func writeJSON(w http.ResponseWriter, status int, value interface{}) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(value)
}

func fail(w http.ResponseWriter, status int, message string) {
	writeJSON(w, status, map[string]string{"error": message})
}

func readBody(r *http.Request, target interface{}) error {
	defer r.Body.Close()
	return json.NewDecoder(http.MaxBytesReader(nil, r.Body, 64*1024)).Decode(target)
}

func (s *service) handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("/health", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]string{"status": "ok"})
	})
	mux.HandleFunc("/v1/auth/challenge", s.authChallenge)
	mux.HandleFunc("/v1/auth/verify", s.authVerify)
	mux.HandleFunc("/v1/", s.api)
	return securityHeaders(mux)
}

func securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Referrer-Policy", "no-referrer")
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		next.ServeHTTP(w, r)
	})
}

func (s *service) authChallenge(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		fail(w, 405, "method not allowed")
		return
	}
	var request struct {
		ID       string `json:"id"`
		Username string `json:"username"`
	}
	if err := readBody(r, &request); err != nil || !validUUID(request.ID) ||
		len(request.Username) < 1 || len(request.Username) > 16 {
		fail(w, 400, "valid Minecraft UUID and username are required")
		return
	}
	id, err := randomServerID()
	if err != nil {
		fail(w, 500, "could not create login challenge")
		return
	}
	s.mu.Lock()
	s.challenges[id] = challenge{request.ID, request.Username, time.Now().Add(2 * time.Minute)}
	s.mu.Unlock()
	writeJSON(w, 200, map[string]string{"serverId": id})
}

func (s *service) authVerify(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		fail(w, 405, "method not allowed")
		return
	}
	var request struct {
		ID       string `json:"id"`
		Username string `json:"username"`
		ServerID string `json:"serverId"`
	}
	if err := readBody(r, &request); err != nil {
		fail(w, 400, "invalid login proof")
		return
	}
	s.mu.Lock()
	ch, ok := s.challenges[request.ServerID]
	s.mu.Unlock()
	if !ok || ch.Expires.Before(time.Now()) || ch.PlayerID != request.ID ||
		!strings.EqualFold(ch.Username, request.Username) {
		fail(w, 401, "login challenge expired or does not match")
		return
	}
	verified, err := checkMojangSession(request.Username, request.ServerID)
	if err != nil {
		fail(w, 401, "Minecraft session could not be verified")
		return
	}
	if !strings.EqualFold(verified, request.ID) {
		fail(w, 401, "Minecraft account UUID does not match")
		return
	}
	token, err := randomID()
	if err != nil {
		fail(w, 500, "could not create account session")
		return
	}
	s.mu.Lock()
	if current, exists := s.challenges[request.ServerID]; !exists ||
		current.PlayerID != request.ID || current.Expires.Before(time.Now()) {
		s.mu.Unlock()
		fail(w, 401, "login challenge expired or was already used")
		return
	}
	delete(s.challenges, request.ServerID)
	s.tokens[token] = credential{request.ID, time.Now().Add(tokenTTL)}
	if old := s.state.Users[request.ID]; old == nil {
		s.state.Users[request.ID] = &user{
			ID: request.ID, Username: request.Username, LastSeen: time.Now().UnixMilli(),
		}
	} else {
		old.Username = request.Username
		old.LastSeen = time.Now().UnixMilli()
	}
	err = s.saveLocked()
	s.mu.Unlock()
	if err != nil {
		fail(w, 500, "could not save account")
		return
	}
	writeJSON(w, 200, map[string]string{"token": token})
}

func mojangHasJoined(username, serverID string) (string, error) {
	endpoint := "https://sessionserver.mojang.com/session/minecraft/hasJoined?username=" +
		url.QueryEscape(username) + "&serverId=" + url.QueryEscape(serverID)
	client := &http.Client{Timeout: 5 * time.Second}
	response, err := client.Get(endpoint)
	if err != nil {
		return "", err
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusOK {
		return "", errors.New("Mojang did not accept session proof")
	}
	var profile struct {
		ID string `json:"id"`
	}
	if err := json.NewDecoder(response.Body).Decode(&profile); err != nil {
		return "", err
	}
	compact := strings.ReplaceAll(profile.ID, "-", "")
	if len(compact) != 32 {
		return "", errors.New("invalid Mojang profile response")
	}
	return compact[:8] + "-" + compact[8:12] + "-" + compact[12:16] + "-" +
		compact[16:20] + "-" + compact[20:], nil
}

func (s *service) authenticate(r *http.Request) (string, bool) {
	fields := strings.Fields(r.Header.Get("Authorization"))
	if len(fields) != 2 || !strings.EqualFold(fields[0], "Bearer") {
		return "", false
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	cred, ok := s.tokens[fields[1]]
	if !ok || cred.Expires.Before(time.Now()) {
		return "", false
	}
	if account := s.state.Users[cred.PlayerID]; account != nil {
		account.LastSeen = time.Now().UnixMilli()
	}
	return cred.PlayerID, true
}

func (s *service) api(w http.ResponseWriter, r *http.Request) {
	playerID, ok := s.authenticate(r)
	if !ok {
		fail(w, 401, "sign in with a valid Minecraft account session")
		return
	}
	path := strings.TrimPrefix(r.URL.Path, "/v1/")
	switch {
	case path == "events" && r.Method == "GET":
		s.events(w, playerID)
	case path == "friends" && r.Method == "GET":
		s.getFriends(w, playerID)
	case path == "friend-requests" && r.Method == "POST":
		s.sendFriendRequest(w, r, playerID)
	case path == "friend-requests/incoming" && r.Method == "GET":
		s.getRequests(w, playerID, true)
	case path == "friend-requests/outgoing" && r.Method == "GET":
		s.getRequests(w, playerID, false)
	case strings.HasPrefix(path, "friend-requests/"):
		s.friendRequestAction(w, r, playerID, strings.TrimPrefix(path, "friend-requests/"))
	case path == "party" && r.Method == "GET":
		s.getParty(w, playerID)
	case path == "party" && r.Method == "POST":
		s.createParty(w, playerID)
	case path == "party/invites" && r.Method == "GET":
		s.getInvites(w, playerID)
	case path == "party/invites" && r.Method == "POST":
		s.sendPartyInvite(w, r, playerID)
	case strings.HasPrefix(path, "party/invites/"):
		s.partyInviteAction(w, r, playerID, strings.TrimPrefix(path, "party/invites/"))
	case path == "party/members/me" && r.Method == "DELETE":
		s.leaveParty(w, playerID)
	case strings.HasPrefix(path, "party/members/") && r.Method == "DELETE":
		s.kickPartyMember(w, playerID, strings.TrimPrefix(path, "party/members/"))
	case path == "party/leader" && r.Method == "POST":
		s.promotePartyMember(w, r, playerID)
	case path == "hosted-sessions" && r.Method == "POST":
		s.registerHostedSession(w, r, playerID)
	case path == "party/warp" && r.Method == "POST":
		s.broadcastWarp(w, r, playerID)
	default:
		fail(w, 404, "Friendlie endpoint was not found")
	}
}

func (s *service) getFriends(w http.ResponseWriter, playerID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	current := s.state.Users[playerID]
	if current == nil {
		fail(w, 401, "account not found")
		return
	}
	friends := make([]map[string]string, 0, len(current.Friends))
	for _, id := range current.Friends {
		item := s.state.Users[id]
		if item == nil {
			continue
		}
		status := "Offline"
		if time.Since(time.UnixMilli(item.LastSeen)) < presenceTTL {
			status = "Online"
		}
		friends = append(friends, map[string]string{"id": id, "username": item.Username, "status": status})
	}
	writeJSON(w, 200, map[string]interface{}{"friends": friends})
}

func (s *service) sendFriendRequest(w http.ResponseWriter, r *http.Request, from string) {
	var body struct {
		TargetID string `json:"targetId"`
		Username string `json:"username"`
	}
	if err := readBody(r, &body); err != nil || !validUUID(body.TargetID) {
		fail(w, 400, "valid targetId and username are required")
		return
	}
	if strings.EqualFold(from, body.TargetID) {
		fail(w, 400, "you cannot friend yourself")
		return
	}
	resolved, err := lookupMojangProfile(body.Username)
	if err != nil || !strings.EqualFold(resolved, body.TargetID) {
		fail(w, 400, "username does not match a real Java Edition profile")
		return
	}
	id, err := randomID()
	if err != nil {
		fail(w, 500, "could not create friend request")
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	sender := s.state.Users[from]
	if sender == nil {
		fail(w, 401, "account not found")
		return
	}
	if contains(sender.Friends, body.TargetID) {
		fail(w, 409, "you are already friends")
		return
	}
	for _, existing := range s.state.Requests {
		if existing.From == from && existing.To == body.TargetID {
			fail(w, 409, "friend request is already pending")
			return
		}
		if existing.From == body.TargetID && existing.To == from {
			fail(w, 409, "accept the incoming request instead")
			return
		}
	}
	s.state.Requests[id] = &friendRequest{id, from, body.TargetID, body.Username}
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save friend request")
		return
	}
	writeJSON(w, 201, map[string]string{"id": id})
}

func mojangProfile(username string) (string, error) {
	if len(username) < 1 || len(username) > 16 {
		return "", errors.New("invalid username")
	}
	endpoint := "https://api.mojang.com/users/profiles/minecraft/" + url.PathEscape(username)
	client := &http.Client{Timeout: 5 * time.Second}
	response, err := client.Get(endpoint)
	if err != nil {
		return "", err
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusOK {
		return "", errors.New("profile not found")
	}
	var profile struct {
		ID string `json:"id"`
	}
	if err := json.NewDecoder(response.Body).Decode(&profile); err != nil {
		return "", err
	}
	compact := strings.ReplaceAll(profile.ID, "-", "")
	if len(compact) != 32 {
		return "", errors.New("invalid profile")
	}
	return compact[:8] + "-" + compact[8:12] + "-" + compact[12:16] + "-" +
		compact[16:20] + "-" + compact[20:], nil
}

func (s *service) getRequests(w http.ResponseWriter, playerID string, incoming bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	requests := make([]map[string]string, 0)
	for _, item := range s.state.Requests {
		if incoming && item.To == playerID {
			name := item.From
			if sender := s.state.Users[item.From]; sender != nil {
				name = sender.Username
			}
			requests = append(requests, map[string]string{"id": item.ID, "playerId": item.From, "username": name})
		} else if !incoming && item.From == playerID {
			name := item.Username
			if target := s.state.Users[item.To]; target != nil {
				name = target.Username
			}
			requests = append(requests, map[string]string{"id": item.ID, "playerId": item.To, "username": name})
		}
	}
	writeJSON(w, 200, map[string]interface{}{"requests": requests})
}

func (s *service) friendRequestAction(w http.ResponseWriter, r *http.Request, playerID, suffix string) {
	parts := strings.Split(suffix, "/")
	id := parts[0]
	s.mu.Lock()
	defer s.mu.Unlock()
	item := s.state.Requests[id]
	if item == nil {
		fail(w, 404, "friend request not found")
		return
	}
	if r.Method == http.MethodDelete && item.From == playerID {
		delete(s.state.Requests, id)
		if err := s.saveLocked(); err != nil {
			fail(w, 500, "could not save request change")
			return
		}
		writeJSON(w, 200, map[string]bool{"ok": true})
		return
	}
	if r.Method != http.MethodPost || len(parts) != 2 || parts[1] != "respond" || item.To != playerID {
		fail(w, 403, "not allowed to change this friend request")
		return
	}
	var body struct {
		Accept bool `json:"accept"`
	}
	if err := readBody(r, &body); err != nil {
		fail(w, 400, "invalid response")
		return
	}
	delete(s.state.Requests, id)
	if body.Accept {
		a, b := s.state.Users[item.From], s.state.Users[item.To]
		if a == nil {
			a = &user{ID: item.From, Username: item.Username}
			s.state.Users[item.From] = a
		}
		if b == nil {
			b = &user{ID: item.To}
			s.state.Users[item.To] = b
		}
		a.Friends = appendUnique(a.Friends, item.To)
		b.Friends = appendUnique(b.Friends, item.From)
	}
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save request response")
		return
	}
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *service) createParty(w http.ResponseWriter, playerID string) {
	id, err := randomID()
	if err != nil {
		fail(w, 500, "could not create party")
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.state.MemberParty[playerID] != "" {
		fail(w, 409, "leave your current party first")
		return
	}
	s.state.Parties[id] = &party{id, playerID, []string{playerID}}
	s.state.MemberParty[playerID] = id
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save party")
		return
	}
	writeJSON(w, 201, map[string]string{"id": id})
}

func (s *service) currentParty(playerID string) *party {
	return s.state.Parties[s.state.MemberParty[playerID]]
}

func (s *service) getParty(w http.ResponseWriter, playerID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	p := s.currentParty(playerID)
	if p == nil {
		writeJSON(w, 200, map[string]interface{}{"party": nil})
		return
	}
	members := make([]map[string]string, 0, len(p.Members))
	for _, id := range p.Members {
		member := s.state.Users[id]
		name, status := id, "Offline"
		if member != nil {
			name = member.Username
			if time.Since(time.UnixMilli(member.LastSeen)) < presenceTTL {
				status = "Online"
			}
		}
		members = append(members, map[string]string{"id": id, "username": name, "status": status})
	}
	leader := p.Leader
	if item := s.state.Users[leader]; item != nil {
		leader = item.Username
	}
	writeJSON(w, 200, map[string]interface{}{"party": map[string]interface{}{
		"id": p.ID, "leader": leader, "members": members,
	}})
}

func (s *service) sendPartyInvite(w http.ResponseWriter, r *http.Request, playerID string) {
	var body struct {
		TargetID string `json:"targetId"`
	}
	if err := readBody(r, &body); err != nil || !validUUID(body.TargetID) {
		fail(w, 400, "valid targetId required")
		return
	}
	id, err := randomID()
	if err != nil {
		fail(w, 500, "could not create party invite")
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	p := s.currentParty(playerID)
	if p == nil || p.Leader != playerID {
		fail(w, 403, "only a party leader can invite players")
		return
	}
	if !contains(s.state.Users[playerID].Friends, body.TargetID) {
		fail(w, 403, "party invites are limited to friends")
		return
	}
	if s.state.MemberParty[body.TargetID] != "" {
		fail(w, 409, "player is already in a party")
		return
	}
	s.state.Invites[id] = &partyInvite{id, p.ID, playerID, body.TargetID, time.Now().Add(inviteTTL).UnixMilli()}
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save invite")
		return
	}
	writeJSON(w, 201, map[string]string{"id": id})
}

func (s *service) getInvites(w http.ResponseWriter, playerID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	items := make([]map[string]interface{}, 0)
	changed := false
	for id, invite := range s.state.Invites {
		if invite.ExpiresAt <= time.Now().UnixMilli() {
			delete(s.state.Invites, id)
			changed = true
			continue
		}
		if invite.To != playerID {
			continue
		}
		sender := s.state.Users[invite.From]
		name := invite.From
		if sender != nil {
			name = sender.Username
		}
		items = append(items, map[string]interface{}{"id": invite.ID, "senderId": invite.From,
			"sender": name, "expiresAt": invite.ExpiresAt})
	}
	if changed {
		if err := s.saveLocked(); err != nil {
			fail(w, 500, "could not save expired invite cleanup")
			return
		}
	}
	writeJSON(w, 200, map[string]interface{}{"invites": items})
}

func (s *service) partyInviteAction(w http.ResponseWriter, r *http.Request, playerID, suffix string) {
	parts := strings.Split(suffix, "/")
	if r.Method != http.MethodPost || len(parts) != 2 || parts[1] != "respond" {
		fail(w, 404, "party invite endpoint not found")
		return
	}
	var body struct {
		Accept bool `json:"accept"`
	}
	if err := readBody(r, &body); err != nil {
		fail(w, 400, "invalid response")
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	invite := s.state.Invites[parts[0]]
	if invite == nil || invite.To != playerID || invite.ExpiresAt <= time.Now().UnixMilli() {
		fail(w, 404, "party invite expired or not found")
		return
	}
	delete(s.state.Invites, invite.ID)
	if body.Accept {
		p := s.state.Parties[invite.PartyID]
		if p == nil {
			fail(w, 404, "party no longer exists")
			return
		}
		if s.state.MemberParty[playerID] != "" {
			fail(w, 409, "leave your current party first")
			return
		}
		p.Members = appendUnique(p.Members, playerID)
		s.state.MemberParty[playerID] = p.ID
	}
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save invite response")
		return
	}
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *service) leaveParty(w http.ResponseWriter, playerID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	p := s.currentParty(playerID)
	if p == nil {
		fail(w, 404, "you are not in a party")
		return
	}
	delete(s.state.MemberParty, playerID)
	p.Members = remove(p.Members, playerID)
	if p.Leader == playerID && len(p.Members) > 0 {
		p.Leader = p.Members[0]
	}
	if len(p.Members) == 0 {
		delete(s.state.Parties, p.ID)
	}
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save party change")
		return
	}
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *service) kickPartyMember(w http.ResponseWriter, playerID, targetID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	p := s.currentParty(playerID)
	if p == nil || p.Leader != playerID {
		fail(w, 403, "only the party leader can kick members")
		return
	}
	if targetID == playerID || !contains(p.Members, targetID) {
		fail(w, 404, "party member not found")
		return
	}
	p.Members = remove(p.Members, targetID)
	delete(s.state.MemberParty, targetID)
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save party change")
		return
	}
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *service) promotePartyMember(w http.ResponseWriter, r *http.Request, playerID string) {
	var body struct {
		TargetID string `json:"targetId"`
	}
	if err := readBody(r, &body); err != nil {
		fail(w, 400, "valid targetId required")
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	p := s.currentParty(playerID)
	if p == nil || p.Leader != playerID || !contains(p.Members, body.TargetID) {
		fail(w, 403, "only the leader can promote a party member")
		return
	}
	p.Leader = body.TargetID
	if err := s.saveLocked(); err != nil {
		fail(w, 500, "could not save party change")
		return
	}
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *service) registerHostedSession(w http.ResponseWriter, r *http.Request, playerID string) {
	var body struct {
		Endpoint string   `json:"endpoint"`
		Allowed  []string `json:"allowedPlayers"`
	}
	if err := readBody(r, &body); err != nil || !validEndpoint(body.Endpoint) {
		fail(w, 400, "a public host:port endpoint is required")
		return
	}
	token, err := randomID()
	if err != nil {
		fail(w, 500, "could not create session token")
		return
	}
	target := warpEvent{body.Endpoint, token, time.Now().UnixMilli()}
	s.mu.Lock()
	s.state.HostedSession[token] = &hostedSession{playerID, target, body.Allowed}
	err = s.saveLocked()
	s.mu.Unlock()
	if err != nil {
		fail(w, 500, "could not save hosted session")
		return
	}
	writeJSON(w, 201, map[string]interface{}{"target": target})
}

func validEndpoint(value string) bool {
	host, port, err := net.SplitHostPort(value)
	if err != nil || host == "" || strings.ContainsAny(host, "/\\ \t\r\n") {
		return false
	}
	if port == "" {
		return false
	}
	for _, char := range port {
		if char < '0' || char > '9' {
			return false
		}
	}
	number, err := strconv.Atoi(port)
	if err != nil {
		return false
	}
	return number > 0 && number <= 65535
}

func (s *service) broadcastWarp(w http.ResponseWriter, r *http.Request, playerID string) {
	var body struct {
		Endpoint string `json:"endpoint"`
		Token    string `json:"token"`
	}
	if err := readBody(r, &body); err != nil {
		fail(w, 400, "invalid warp destination")
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	var event warpEvent
	if body.Token != "" {
		session := s.state.HostedSession[body.Token]
		if session == nil || session.Host != playerID || session.Target.Endpoint != body.Endpoint {
			fail(w, 403, "hosted session token is invalid")
			return
		}
		event = session.Target
		for _, recipient := range session.Allowed {
			if recipient != playerID && contains(s.state.Users[playerID].Friends, recipient) {
				s.warps[recipient] = append(s.warps[recipient], event)
			}
		}
	} else {
		p := s.currentParty(playerID)
		if p == nil || p.Leader != playerID {
			fail(w, 403, "only the party leader can broadcast a server destination")
			return
		}
		if !validEndpoint(body.Endpoint) {
			fail(w, 400, "server destination must be host:port")
			return
		}
		event = warpEvent{Endpoint: body.Endpoint, CreatedAt: time.Now().UnixMilli()}
		for _, recipient := range p.Members {
			if recipient != playerID {
				s.warps[recipient] = append(s.warps[recipient], event)
			}
		}
	}
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *service) events(w http.ResponseWriter, playerID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	events := s.warps[playerID]
	s.warps[playerID] = nil
	writeJSON(w, 200, map[string]interface{}{"warps": events})
}

func contains(items []string, value string) bool {
	for _, item := range items {
		if item == value {
			return true
		}
	}
	return false
}

func appendUnique(items []string, value string) []string {
	if contains(items, value) {
		return items
	}
	return append(items, value)
}

func remove(items []string, value string) []string {
	result := items[:0]
	for _, item := range items {
		if item != value {
			result = append(result, item)
		}
	}
	return result
}

func main() {
	address := os.Getenv("FRIENDLIE_LISTEN")
	if address == "" {
		address = "127.0.0.1:8080"
	}
	statePath := os.Getenv("FRIENDLIE_DATA")
	if statePath == "" {
		statePath = "data/friendlie.json"
	}
	s, err := newService(statePath)
	if err != nil {
		log.Fatal(err)
	}
	log.Printf("Friendlie backend listening on %s (state: %s)", address, statePath)
	server := &http.Server{
		Addr: address, Handler: s.handler(), ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout: 15 * time.Second, WriteTimeout: 15 * time.Second, IdleTimeout: 60 * time.Second,
	}
	cert := os.Getenv("FRIENDLIE_TLS_CERT")
	key := os.Getenv("FRIENDLIE_TLS_KEY")
	if (cert == "") != (key == "") {
		log.Fatal("set both FRIENDLIE_TLS_CERT and FRIENDLIE_TLS_KEY, or neither")
	}
	if cert != "" {
		log.Fatal(server.ListenAndServeTLS(cert, key))
	}
	log.Fatal(server.ListenAndServe())
}
