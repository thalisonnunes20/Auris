package remote

import (
	"encoding/json"
	"sync"
	"time"
)

type DeviceInfo struct {
	DeviceID   string  `json:"device_id"`
	DeviceName string  `json:"device_name"`
	Title      string  `json:"title,omitempty"`
	Artist     string  `json:"artist,omitempty"`
	ArtworkURI string  `json:"artwork_uri,omitempty"`
	PositionMs int64   `json:"position_ms"`
	DurationMs int64   `json:"duration_ms"`
	Volume     float64 `json:"volume"`
	IsPlaying  bool    `json:"is_playing"`
	LastSeenAt int64   `json:"last_seen_at"`
}

type Command struct {
	ID         string          `json:"id"`
	Action     string          `json:"action"` // play_queue, toggle_play, next, previous, seek, set_volume
	Tracks     json.RawMessage `json:"tracks,omitempty"`
	StartIndex int             `json:"start_index"`
	PositionMs int64           `json:"position_ms,omitempty"`
	Volume     float64         `json:"volume,omitempty"`
	CreatedAt  int64           `json:"created_at"`
}

type deviceState struct {
	info     DeviceInfo
	commands []Command
}

type Hub struct {
	mu      sync.Mutex
	devices map[string]map[string]*deviceState // userID -> deviceID -> state
}

func NewHub() *Hub {
	return &Hub{
		devices: make(map[string]map[string]*deviceState),
	}
}

func (h *Hub) Heartbeat(userID string, info DeviceInfo) []Command {
	h.mu.Lock()
	defer h.mu.Unlock()

	if userID == "" {
		userID = "default"
	}
	userMap, ok := h.devices[userID]
	if !ok {
		userMap = make(map[string]*deviceState)
		h.devices[userID] = userMap
	}

	info.LastSeenAt = time.Now().Unix()
	st, exists := userMap[info.DeviceID]
	if !exists {
		st = &deviceState{}
		userMap[info.DeviceID] = st
	}
	st.info = info

	cmds := st.commands
	st.commands = nil
	if cmds == nil {
		return []Command{}
	}
	return cmds
}

func (h *Hub) ListDevices(userID string) []DeviceInfo {
	h.mu.Lock()
	defer h.mu.Unlock()

	if userID == "" {
		userID = "default"
	}
	userMap := h.devices[userID]
	if len(userMap) == 0 {
		return []DeviceInfo{}
	}

	cutoff := time.Now().Unix() - 30
	out := make([]DeviceInfo, 0, len(userMap))
	for id, st := range userMap {
		if st.info.LastSeenAt < cutoff {
			delete(userMap, id)
			continue
		}
		out = append(out, st.info)
	}
	return out
}

func (h *Hub) Enqueue(userID, targetDeviceID string, cmd Command) bool {
	h.mu.Lock()
	defer h.mu.Unlock()

	if userID == "" {
		userID = "default"
	}
	userMap := h.devices[userID]
	st, ok := userMap[targetDeviceID]
	if !ok {
		return false
	}
	cmd.CreatedAt = time.Now().Unix()
	st.commands = append(st.commands, cmd)
	return true
}
