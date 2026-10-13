import './Card.css'

function Card({ title, description }) {
  return (
    <div className="common-card">
      <div className="common-card-title">
        {title}
      </div>

      <div className="common-card-description">
        {description}
      </div>
    </div>
  )
}

export default Card