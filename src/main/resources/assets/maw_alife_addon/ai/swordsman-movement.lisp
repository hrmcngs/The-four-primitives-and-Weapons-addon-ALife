(defun square (number)
  (* number number))

(defun length-xz (x z)
  (sqrt (+ (square x) (square z))))

;; Use visible displacement, discard teleport-sized jumps, and smooth knockback.
(defun filter-velocity (previous-x previous-z sample-x sample-z elapsed)
  (let* ((valid-time (and (> elapsed 0) (<= elapsed 3)))
         (scale (if valid-time (/ 1 elapsed) 0))
         (x (* sample-x scale))
         (z (* sample-z scale))
         (speed (length-xz x z))
         (weight (if (and valid-time (<= speed 3.5)) 0.45 0))
         (sample-weight (if (and valid-time (<= speed 3.5))
                            (* 0.55 (min 1 (/ 0.8 (max 0.001 speed)))) 0)))
    (values (+ (* weight previous-x) (* sample-weight x))
            (+ (* weight previous-z) (* sample-weight z)))))

;; Closing is positive when the opponent moves toward the swordsman.
(defun relative-motion (dx dz vx vz)
  (let* ((length (max 0.0001 (length-xz dx dz))))
    (values (/ (- (+ (* vx dx) (* vz dz))) length)
            (/ (- (* dx vz) (* dz vx)) length))))

(defun pursuit-lead (distance closing speed)
  (min 6 (max 1 (/ distance (max 0.15 (+ speed (* 0.9 closing) 0.45))))))

(defun strike-lead (windup)
  (min 5 (* 0.4 windup)))

(defun pursuit-speed (closing lateral)
  (min 1.3 (max 1.05 (+ 1.08 (* -0.75 closing) (* 0.35 (abs lateral))))))

(defun zigzag-width (lateral)
  (min 1.7 (max 0.8 (- 1.55 (* 1.5 (abs lateral))))))

(defun prediction (vx vz lead limit)
  (let* ((scale (min lead (/ limit (max 0.0001 (length-xz vx vz))))))
    (values (* vx scale) (* vz scale))))

(defun maneuver (action dx dz facing-x facing-z distance closing lateral side failures)
  (let* ((length (max 0.0001 (length-xz dx dz)))
         (toward-x (/ dx length))
         (toward-z (/ dz length))
         (side-x (* (- toward-z) side))
         (side-z (* toward-x side))
         (retreating (eq action :retreat))
         (flanking (eq action :flank))
         (retry-retreat (and retreating (= failures 1)))
         (flank-x (* (- facing-z) side 1.85))
         (flank-z (* facing-x side 1.85))
         (rear-x (- dx (* facing-x 1.05)))
         (rear-z (- dz (* facing-z 1.05)))
         (step (min 2.7 (max 0.15 (- distance 1.8))))
         (zigzag (zigzag-width lateral)))
    (values
      (cond (retry-retreat (* (- side-x toward-x) 1.6))
            (retreating (* toward-x -3))
            (flanking (+ rear-x flank-x))
            (t (+ (* toward-x step) (* side-x zigzag))))
      (cond (retry-retreat (* (- side-z toward-z) 1.6))
            (retreating (* toward-z -3))
            (flanking (+ rear-z flank-z))
            (t (+ (* toward-z step) (* side-z zigzag))))
      (cond (retreating (* side-x -2)) (flanking (- rear-x flank-x)) (t dx))
      (cond (retreating (* side-z -2)) (flanking (- rear-z flank-z)) (t dz))
      (cond (retreating 1.3) (flanking 1.15) (t (max 1.18 (pursuit-speed closing lateral)))))))

(defun dodge-direction (vx vz side)
  (let* ((length (max 0.0001 (length-xz vx vz))))
    (values (/ (* (- vz) side) length) (/ (* vx side) length))))

(defun scan-heading (yaw elapsed)
  (let* ((angle (+ yaw (* (min 120 (+ 55 (* elapsed 2))) (sin (* elapsed 0.15)))))
         (radians (* angle 0.017453292519943295)))
    (values (* -4 (sin radians)) (* 4 (cos radians)))))

(defun route-plan (has-progress distance-progress-squared stalled-ticks same-mode
                   navigation-stuck navigation-done destination-shift-squared failures has-target direct-mode)
  (let* ((progress (or (not has-progress) (> distance-progress-squared 0.16)))
         (stuck (and same-mode (or navigation-stuck (and (not progress) (>= stalled-ticks 16))))))
    (values
      (cond
        ((and same-mode (not navigation-done) (not stuck) (< destination-shift-squared 2.25)) :keep-path)
        ((and has-target (= failures 2)) :detour)
        ((and has-target direct-mode (or stuck (= failures 1))) :direct)
        (t :waypoint))
      progress stuck)))

(defun route-feedback (found complete failures)
  (values (if (or complete (= failures 2)) 0 (+ failures 1))
          (if found 9 5)))

(defun maneuver-route (action primary-open secondary-open failures)
  (cond
    ((and (eq action :retreat) (>= failures 2)) :detour)
    (primary-open :waypoint)
    (secondary-open :alternate)
    ((eq action :retreat) :detour)
    (t :direct)))

(defun zigzag-turn-delay (distance)
  (if (> distance 5) 23 0))

(defun keep-moving (current requested elapsed)
  (and (< elapsed 10)
       (and (or (eq requested :approach) (eq requested :zigzag) (eq requested :flank))
                (not (eq current :retreat))
                (not (eq current requested)))))

(defun travel-speed (previous requested urgent)
  (let* ((step (if urgent 0.18 0.08)))
    (+ previous (max (- step) (min step (- requested previous))))))

;; Short sidesteps only when deliberately evading; recovery is a stable stance.
(defun footwork (distance reach closing recovering phase)
  (let* ((spacing (- distance (max 1.3 (- reach 0.65))))
         (forward (if (<= (abs spacing) 0.35) 0
                      (max -0.25 (min (if recovering 0 0.32) (* spacing 0.35)))))
         (side (if (and (not recovering) (< phase 6)) 0.32 0)))
    (values (and (> distance 0.65) (<= distance (+ reach (if recovering 0.35 1.15))))
            forward side)))
